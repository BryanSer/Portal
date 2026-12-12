const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const os = require("node:os");
const path = require("node:path");
const { Miniflare, Log, LogLevel } = require("miniflare");

const repositoryRoot = path.resolve(__dirname, "..");

async function runGame(game, temporaryRoot) {
  const isNana = game === "nana";
  const name = isNana ? "nana-web" : "samedream-web";
  const classes = isNana
    ? { ROOMS: "NanaRoomDurableObject" }
    : { ROOMS: "RoomDurableObject", CATALOG: "LevelCatalogDurableObject" };
  const workerPath = path.join(repositoryRoot, "games", game, "deploy/cloudflare-web/.cloudflare/output/v1/workers/default/bundle/worker.js");
  const contents = await fs.readFile(workerPath, "utf8");
  const exports = {};
  const env = {};
  for (const [binding, exportName] of Object.entries(classes)) {
    exports[exportName] = { type: "durable-object", storage: "sqlite" };
    env[binding] = { type: "durable-object", worker: name, exportName };
  }
  const attemptedExternalRequests = [];
  const instance = new Miniflare({
    host: "127.0.0.1",
    cf: false,
    telemetry: { enabled: false },
    enableDevRegistry: false,
    log: new Log(LogLevel.ERROR),
    resourcePersistencePath: path.join(temporaryRoot, game, "storage"),
    resourceTmpPath: path.join(temporaryRoot, game, "tmp"),
    workers: [{
      config: {
        name,
        compatibilityDate: "2026-09-21",
        manifest: { mainModule: "worker.js", modules: { "worker.js": { type: "esm", contents } } },
        env,
        exports,
      },
      dev: {
        rootPath: temporaryRoot,
        outboundService: {
          type: "fetcher",
          handler(request) {
            attemptedExternalRequests.push(request.url);
            throw new Error("External network access is disabled in Worker tests");
          },
        },
      },
    }],
  });
  const sockets = [];
  async function json(origin, resource, body) {
    const response = await instance.dispatchFetch(origin + resource, body === undefined ? undefined : {
      method: "POST",
      headers: { "content-type": "application/json", "X-Nana-Client": "web" },
      body: JSON.stringify(body),
    });
    const text = await response.text();
    assert.ok(response.ok, `${game} ${resource} returned ${response.status}: ${text}`);
    return JSON.parse(text);
  }
  try {
    const originalOrigin = isNana ? "https://nana.samedream.app" : "https://samedream.app";
    const newOrigin = isNana ? originalOrigin : "https://dream.samedream.app";
    assert.equal((await json(originalOrigin, "/api/health")).status, "ok");
    assert.equal((await json(newOrigin, "/api/health")).status, "ok");

    if (!isNana) {
      assert.deepEqual(await json(originalOrigin, "/api/levels/community"), []);
      const before = await json(originalOrigin, "/api/stats");
      await json(originalOrigin, "/api/stats/event", { event: "pv" });
      assert.equal((await json(newOrigin, "/api/stats")).pageViews, before.pageViews + 1);
    }
    const host = await json(originalOrigin, "/api/rooms", { nickname: "Local host" });
    assert.match(host.roomCode, /^[A-Z0-9]{4,8}$/);
    assert.ok(host.playerId);
    assert.ok(host.sessionToken);
    const guest = await json(newOrigin, `/api/rooms/${host.roomCode}/join`, { nickname: "Local guest" });
    assert.equal(guest.roomCode, host.roomCode);
    assert.notEqual(guest.playerId, host.playerId);
    assert.ok(guest.sessionToken);

    const statePath = isNana ? `/api/rooms/${host.roomCode}/state` : `/api/agent/rooms/${host.roomCode}/state`;
    const oldPayload = await json(originalOrigin, statePath + "?token=" + encodeURIComponent(host.sessionToken));
    const newPayload = await json(newOrigin, statePath + "?token=" + encodeURIComponent(host.sessionToken));
    const oldState = isNana ? oldPayload.view : oldPayload;
    const newState = isNana ? newPayload.view : newPayload;
    assert.equal(oldState.roomCode, host.roomCode);
    assert.equal(newState.roomCode, host.roomCode);
    assert.deepEqual(newState.players.map(player => player.playerId).sort(), [host.playerId, guest.playerId].sort());

    for (const [origin, player] of [[originalOrigin, host], [newOrigin, guest]]) {
      const response = await instance.dispatchFetch(origin + `/ws/room/${host.roomCode}?token=` + encodeURIComponent(player.sessionToken), {
        headers: { Upgrade: "websocket" },
      });
      assert.equal(response.status, 101);
      assert.ok(response.webSocket);
      response.webSocket.accept();
      sockets.push(response.webSocket);
    }
    assert.deepEqual(attemptedExternalRequests, []);
    console.log(`${game}: health, room creation, joining, shared room state, and two WebSocket handshakes passed`);
  } finally {
    for (const socket of sockets) socket.close(1000, "Local test complete");
    await instance.dispose();
  }
}

async function main() {
  const temporaryRoot = await fs.mkdtemp(path.join(os.tmpdir(), "portal-worker-tests-"));
  try {
    await runGame("nana", temporaryRoot);
    await runGame("dream", temporaryRoot);
  } finally {
    await fs.rm(temporaryRoot, { recursive: true, force: true });
  }
}

main().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
