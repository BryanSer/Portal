#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
DEPLOY_DIR="$ROOT_DIR/deploy/cloudflare-web"
PUBLIC_DIR="$DEPLOY_DIR/public"

echo "==> 1. Building shared-core JS ES module library & Compose WasmJS bundle..."
cd "$ROOT_DIR"
./gradlew :shared-core:jvmTest :server:test :shared-core:jsBrowserProductionLibraryDistribution :composeApp:wasmJsBrowserDistribution

echo "==> 2. Syncing Kotlin/JS engine into deploy/cloudflare-web/src/engine..."
rm -rf "$DEPLOY_DIR/src/engine"
mkdir -p "$DEPLOY_DIR/src/engine"
cp "$ROOT_DIR/shared-core/build/dist/js/productionLibrary/"*.mjs "$DEPLOY_DIR/src/engine/"

echo "==> 3. Syncing Compose WasmJS static bundle into deploy/cloudflare-web/public..."
rm -rf "$PUBLIC_DIR"
mkdir -p "$PUBLIC_DIR"
cp -R "$ROOT_DIR/composeApp/build/dist/wasmJs/productionExecutable/"* "$PUBLIC_DIR/"

# Strip large sourcemaps from production upload
rm -f "$PUBLIC_DIR"/*.map

echo "==> 4. Generating parallel <link rel=preload>, cache-busting query, and immutable _headers..."
python3 - "$PUBLIC_DIR" <<'PYEOF'
import hashlib
import os
import re
import sys
from pathlib import Path

pub = Path(sys.argv[1])
index_path = pub / "index.html"
html = index_path.read_text(encoding="utf-8")

# Hash nanaWeb.js & nana_zh.ttf for immutable caching with automatic cache-bust on every change
js_path = pub / "nanaWeb.js"
js_hash = hashlib.sha256(js_path.read_bytes()).hexdigest()[:10] if js_path.exists() else "v1"

wasm_files = sorted(p.name for p in pub.glob("*.wasm"))
font_rel = "composeResources/nana.composeapp.generated.resources/font/nana_zh.ttf"
font_path = pub / font_rel
font_hash = hashlib.sha256(font_path.read_bytes()).hexdigest()[:10] if font_path.exists() else "v1"

total_raw_bytes = sum((pub / w).stat().st_size for w in wasm_files)
if font_path.exists():
    total_raw_bytes += font_path.stat().st_size

preload_lines = [
    f'  <link rel="preload" href="nanaWeb.js?v={js_hash}" as="script" />'
]
for w in wasm_files:
    preload_lines.append(f'  <link rel="preload" href="{w}" as="fetch" crossorigin="anonymous" />')
if font_path.exists():
    preload_lines.append(f'  <link rel="preload" href="{font_rel}?v={font_hash}" as="fetch" crossorigin="anonymous" />')

html = html.replace("  <!-- NANA_PRELOADS -->", "\n".join(preload_lines))
html = html.replace('src="nanaWeb.js"', f'src="nanaWeb.js?v={js_hash}"')
html = re.sub(
    r"/\*\s*NANA_FONT_VER\s*\*/\s*\"[^\"]*\"",
    f'"{font_hash}"',
    html,
)
html = re.sub(
    r"/\*\s*NANA_EXPECTED_BYTES\s*\*/\s*\d+",
    str(max(total_raw_bytes, 1000000)),
    html,
)
index_path.write_text(html, encoding="utf-8")

headers_content = """# Immutable long-term caching for content-hashed Wasm binaries and versioned JS/font assets
/*.wasm
  Cache-Control: public, max-age=31536000, immutable

/nanaWeb.js
  Cache-Control: public, max-age=31536000, immutable

/composeResources/*
  Cache-Control: public, max-age=31536000, immutable

/
  Cache-Control: public, max-age=0, must-revalidate

/index.html
  Cache-Control: public, max-age=0, must-revalidate
"""
(pub / "_headers").write_text(headers_content, encoding="utf-8")

print(f"Injected preloads for: nanaWeb.js?v={js_hash}, {', '.join(wasm_files)}, {font_rel}?v={font_hash}")
print(f"Total expected raw engine+font bytes: {total_raw_bytes:,}")
PYEOF

echo "==> Sync complete! Ready to run './deploy.sh' inside $DEPLOY_DIR."
