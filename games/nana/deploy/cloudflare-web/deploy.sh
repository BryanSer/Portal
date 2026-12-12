#!/usr/bin/env bash
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$DEPLOY_DIR"

echo "==> Building Cloudflare Worker & Assets bundle..."
rm -rf .cloudflare/output
"$DEPLOY_DIR/../../../../node_modules/.bin/cf-wrangler" build

# Compatibility shim for cf CLI v0.15.0 (reads v0 while wrangler 4.173+ emits v1)
if [ -d ".cloudflare/output/v1" ] && [ ! -d ".cloudflare/output/v0" ]; then
  mkdir -p .cloudflare/output/v0/workers
  printf '{"buildContext":{"isPreview":false}}' > .cloudflare/output/v0/config.json
  ln -s ../../v1/workers/default .cloudflare/output/v0/workers/default
fi

echo "==> Deploying to Cloudflare (nana.samedream.app)..."
cf deploy --prebuilt
