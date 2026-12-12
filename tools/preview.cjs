// Loopback-only preview. Use the compiled game Workers and temporary local room data.
const fs = require("node:fs/promises");
const http = require("node:http");
const path = require("node:path");
const zlib = require("node:zlib");
const { Miniflare, convertV4MiniflareOptions, Response } = require("miniflare");

const root = path.resolve(__dirname, "..");
const host = "127.0.0.1";
const port = Number(process.env.PORT || 4173);
const local = offset => "http://" + host + ":" + (port + offset);
const origins = new Map([
  ["https://samedream.app", local(0)],
  ["https://dream.samedream.app", local(1)],
  ["https://nana.samedream.app", local(2)],
  [process.env.SHARED_ASSETS_ORIGIN || "https://assets.samedream.app", local(0)],
]);
const types = {
  ".html": "text/html; charset=utf-8", ".js": "text/javascript; charset=utf-8",
  ".svg": "image/svg+xml", ".png": "image/png", ".css": "text/css; charset=utf-8",
  ".wasm": "application/wasm", ".ttf": "font/ttf", ".txt": "text/plain",
};

async function readAsset(folder, url) {
  let name = new URL(url).pathname;
  if (name.endsWith("/")) name += "index.html";
  if (name === "/migrate-receive") name += ".html";
  const file = path.resolve(folder, "." + name);
  const type = types[path.extname(file)];
  if (!type || !file.startsWith(folder + path.sep)) return null;
  let body;
  try { body = await fs.readFile(file); } catch { return null; }
  if (type.startsWith("text/")) {
    let text = body.toString();
    for (const [online, preview] of origins) text = text.replaceAll(online, preview);
    body = Buffer.from(text);
  }
  return { body, type };
}

const workers = [];
let storage;
async function startGame(game, offset) {
  const base = path.join(root, "games", game, "deploy/cloudflare-web");
  const output = path.join(base, ".cloudflare/output/v1/workers/default");
  const config = JSON.parse(await fs.readFile(path.join(output, "worker.config.json"), "utf8"));
  const durableObjects = {};
  for (const [key, binding] of Object.entries(config.env)) {
    if (binding.type === "durable-object") durableObjects[key] = { className: binding.exportName, useSQLite: true };
  }
  const worker = new Miniflare(convertV4MiniflareOptions({
    name: config.name, host, port: port + offset, modules: true, cf: false,
    compatibilityDate: config.compatibilityDate,
    scriptPath: path.join(output, "bundle", config.manifest.mainModule),
    durableObjects, durableObjectsPersist: path.join(storage, game),
    serviceBindings: {
      ASSETS: async request => {
        const asset = await readAsset(path.join(base, "public"), request.url);
        return asset ? new Response(asset.body, { headers: { "Content-Type": asset.type } })
          : new Response("Not found", { status: 404 });
      },
    },
    outboundService: () => new Response("Local preview only", { status: 503 }),
  }));
  workers.push(worker);
  await worker.ready;
}

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, local(0));
    const shared = /^\/(skiko|fonts)\//.test(url.pathname);
    const asset = await readAsset(path.join(root, "deploy", shared ? "assets" : "portal", "public"), url.href);
    if (!asset) return res.writeHead(404).end();
    res.setHeader("Content-Type", asset.type);
    if (shared) {
      res.setHeader("Access-Control-Allow-Origin", "*");
      res.setHeader("Cache-Control", "public, max-age=31536000, immutable");
    } else res.setHeader("Cache-Control", "no-store");
    if (/\bgzip\b/.test(req.headers["accept-encoding"] || "")) {
      res.setHeader("Content-Encoding", "gzip");
      res.setHeader("Vary", "Accept-Encoding");
      return res.end(zlib.gzipSync(asset.body));
    }
    res.end(asset.body);
  } catch { res.writeHead(500).end(); }
});
async function stop() {
  server.close();
  server.closeAllConnections();
  await Promise.all(workers.map(worker => worker.dispose()));
  if (storage) await fs.rm(storage, {recursive: true, force: true});
}
async function main() {
  await fs.access(path.join(root, "deploy/portal/public/index.html"));
  storage = await fs.mkdtemp(path.join(require("node:os").tmpdir(), "same-dream-local-"));
  await startGame("dream", 1);
  await startGame("nana", 2);
  server.once("error", error => { console.error(error.message); process.exitCode = 1; stop(); });
  server.listen(port, host, () => console.log("本地桌游室 " + local(0)));
}
process.once("SIGINT", stop);
process.once("SIGTERM", stop);
main().catch(async error => {
  console.error(error.message, "\n请先运行 npm run build 和 npm run bundle");
  process.exitCode = 1;
  await stop();
});
