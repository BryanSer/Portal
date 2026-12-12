"""Build the portal and independently releasable games. Never contacts Cloudflare."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
DEPLOY = ROOT / "deploy"
PORTAL = ROOT / "apps/portal"
FONTS = ROOT / "platform/fonts"
SHARED = DEPLOY / "assets/public"
SKIKO_LOCK = ROOT / "platform/skiko.sha256"
ENTRIES = {"nana": "nanaWeb.js", "dream": "samedreamWeb.js"}
DEFAULT_ORIGIN = "https://assets.samedream.app"


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def replace_dir(source, target):
    """Only replace a generated directory after the new files validate."""
    if target.is_dir():
        shutil.rmtree(target)
    source.rename(target)


def portal_assets(origin, skiko_hash):
    if not origin:
        return []
    # A portal-only build needs no Gradle outputs, even in a clean checkout.
    # Only advance the pin when the two packaged games agreed on the runtime.
    runtime = skiko_hash or SKIKO_LOCK.read_text().strip()
    if not re.fullmatch(r"[0-9a-f]{64}", runtime):
        raise ValueError("Invalid Skiko digest. Refresh with npm run build.")
    if skiko_hash and (not SKIKO_LOCK.exists() or SKIKO_LOCK.read_text().strip() != runtime):
        SKIKO_LOCK.write_text(runtime + "\n")
    return [f"{origin}/skiko/{runtime}.wasm", f"{origin}/fonts/{digest(FONTS / 'zh.ttf')}.ttf"]


def portal(origin, skiko_hash=None):
    target = DEPLOY / "portal"
    with tempfile.TemporaryDirectory(dir=target) as work:
        public = Path(work) / "public"
        shutil.copytree(PORTAL, public, ignore=shutil.ignore_patterns(".DS_Store", "*.md"))
        core = ROOT / "games/dream/composeApp/src/wasmJsMain/resources/migration-core.js"
        shutil.copyfile(core, public / "migrate/migration-core.js")
        shutil.copyfile(target / "_headers", public / "_headers")
        index = public / "index.html"
        html = index.read_text()
        marker = "/* SHARED_ASSETS */ []"
        if "<!-- MIGRATION_NOTICE -->" not in html or html.count(marker) != 1:
            raise ValueError("Missing portal template marker")
        html = html.replace(marker, json.dumps(portal_assets(origin, skiko_hash)))
        html = html.replace("<!-- MIGRATION_NOTICE -->", """<link rel="stylesheet" href="/migrate/notice.css">
  <script defer src="/migrate/migration-core.js"></script>
  <script defer src="/migrate/notice.js"></script>""")
        index.write_text(html)
        replace_dir(public, target / "public")
    print("portal → deploy/portal/public")


def build_games(target, origin, offline):
    env = dict(os.environ, SHARED_ASSETS_ORIGIN=origin)
    command = ["./gradlew", "--no-daemon", "--max-workers=2"]
    if offline:
        env["YARN_OFFLINE"] = "true"
        command.append("--offline")
    command.append(":build" if target == "all" else f":games:{target}:build")
    subprocess.run(command, cwd=ROOT, env=env, check=True)


def place_asset(source, folder, public, origin):
    relative = f"{folder}/{digest(source)}{source.suffix}"
    destination = (SHARED if origin else public) / relative
    destination.parent.mkdir(parents=True, exist_ok=True)
    if not destination.is_file() or digest(destination) != digest(source):
        shutil.copyfile(source, destination)
    return f"{origin}/{relative}"


def inject(html, entry, js_url, wasm_urls, font_url, total):
    preload = [f'<link rel="preload" href="{js_url}" as="script" />']
    preload += [f'<link rel="preload" href="{url}" as="fetch" crossorigin="anonymous" />'
                for url in [*wasm_urls, font_url]]
    preload.append(f'<script>window.__SHARED_FONT_URL = {json.dumps(font_url)};</script>')
    html, markers = re.subn(r'<!-- (?:NANA|APP)_PRELOADS -->', '\n  '.join(preload), html)
    html, budgets = re.subn(r'/\*\s*(?:NANA_EXPECTED_BYTES|__APP_BYTE_BUDGET__)\s*\*/\s*\d+', str(total), html)
    if markers != 1 or budgets != 1 or html.count(f'src="{entry}"') != 1:
        raise ValueError(f"Unexpected HTML template for {entry}")
    return html.replace(f'src="{entry}"', f'src="{js_url}"')


def package_game(game, origin):
    root = ROOT / "games" / game
    dist = root / "composeApp/build/dist/wasmJs/productionExecutable"
    library = root / "shared-core/build/dist/js/productionLibrary"
    target = root / "deploy/cloudflare-web"
    entry = ENTRIES[game]
    js = dist / entry
    engine_name = ("samedream" if game == "dream" else game) + "-shared-core.mjs"
    if not (library / engine_name).is_file() or not js.is_file():
        raise FileNotFoundError(f"Build {game} first, cannot find {engine_name} or {entry}")
    common_font = FONTS / "zh.ttf"
    local_wasm = sorted(dist.glob("*.wasm"))
    skiko = list((dist / "skiko").glob("*.wasm"))
    if len(local_wasm) != (1 if origin else 2) or len(skiko) != (1 if origin else 0):
        raise ValueError(f"{game}: wrong Wasm layout. Rebuild without --skip-gradle and check the asset origin.")
    if origin and skiko[0].stem != digest(skiko[0]):
        raise ValueError("Skiko is not content-addressed")
    with tempfile.TemporaryDirectory(dir=target) as tmp:
        engine, public = Path(tmp) / "engine", Path(tmp) / "public"
        engine.mkdir()
        for module in library.glob("*.mjs"):
            shutil.copy2(module, engine / module.name)
        shutil.copytree(dist, public, ignore=shutil.ignore_patterns("*.map", "*.ttf", "skiko", ".DS_Store"))
        urls = [p.name for p in local_wasm]
        if origin:
            url = place_asset(skiko[0], "skiko", public, origin)
            if url not in js.read_text():
                raise ValueError(f"{game}: webpack did not embed {url}")
            urls.append(url)
            shutil.copyfile(SHARED.parent / "_headers", SHARED / "_headers")
        font_url = place_asset(common_font, "fonts", public, origin)
        shutil.copyfile(FONTS / "OFL.txt", (SHARED if origin else public) / "fonts/OFL.txt")
        if game == "dream":
            shutil.copyfile(PORTAL / "migrate/migration.css", public / "migration.css")
        size = sum(p.stat().st_size for p in local_wasm + skiko + [common_font])
        js_url = f"{entry}?v={digest(js)[:16]}"
        index = public / "index.html"
        index.write_text(inject(index.read_text(), entry, js_url, urls, font_url, size))
        headers = (ROOT / "tooling/game-headers").read_text().replace("/*Web.js", f"/{entry}")
        if not origin:
            headers += "\n/fonts/*\n  Cache-Control: public, max-age=31536000, immutable\n"
        (public / "_headers").write_text(headers)
        replace_dir(engine, target / "src/engine")
        replace_dir(public, target / "public")
    print(f"{game} → {target.relative_to(ROOT)}/public ({size:,} bytes of Wasm and font)")
    return [p.stem for p in skiko]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["all", "portal", *ENTRIES], default="all", nargs="?")
    parser.add_argument("--standalone", action="store_true", help="Keep all game resources on the game host")
    parser.add_argument("--skip-gradle", action="store_true", help="Repack an existing matching build")
    parser.add_argument("--offline", action="store_true", help="Use cached Gradle and Yarn dependencies")
    args = parser.parse_args()
    origin = "" if args.standalone else os.environ.get("SHARED_ASSETS_ORIGIN", DEFAULT_ORIGIN).rstrip("/")
    parsed = urlsplit(origin)
    if origin and (parsed.scheme not in ("https", "http") or not parsed.hostname or parsed.username
                   or parsed.path or parsed.query or parsed.fragment or re.search(r'[^\w.\-:/\[\]]', origin)):
        parser.error("SHARED_ASSETS_ORIGIN must be a plain HTTP(S) origin")
    games = [game for game in ENTRIES if args.target in ("all", game)]
    if games and not args.skip_gradle:
        build_games(args.target, origin, args.offline)
    hashes = set()
    for game in games:
        hashes.update(package_game(game, origin))
    if len(hashes) > 1:
        raise ValueError("Games use different Skiko runtimes")
    if args.target in ("portal", "all"):
        portal(origin, next(iter(hashes), None))


if __name__ == "__main__":
    main()
