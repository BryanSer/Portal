"""Run Wrangler's local bundler. Does not upload, deploy or modify DNS."""
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[1]
for folder in ["deploy/portal", "deploy/assets", "games/nana/deploy/cloudflare-web", "games/dream/deploy/cloudflare-web"]:
    cwd = root / folder
    if not (cwd / "public/_headers").is_file():
        raise SystemExit(f"{folder}: run npm run build before bundling")
    print(f"Bundling {folder}", flush=True)
    subprocess.run([str(root / "node_modules/.bin/cf-wrangler"), "build"], cwd=cwd, check=True)
