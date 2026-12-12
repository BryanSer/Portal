const test = require("node:test");
const assert = require("node:assert/strict");

test("front route only takes portal and progress files", async t => {
  const { default: worker } = await import("../deploy/portal/worker.mjs");
  const env = { ASSETS: { fetch: () => "portal" } };
  const passthrough = t.mock.method(globalThis, "fetch", req => req);
  for (const path of ["/", "/index.html", "/dream.svg", "/nana.svg", "/migrate", "/migrate/notice.js"]) {
    const request = new Request("https://samedream.app" + path);
    assert.equal(worker.fetch(request, env), "portal");
  }
  assert.equal(passthrough.mock.callCount(), 0);
  for (const path of ["/agent", "/agent/join/ABC123?format=json", "/api/rooms", "/ws/room/ABC123", "/samedreamWeb.js?v=old", "/old.wasm"]) {
    const request = new Request("https://samedream.app" + path,
      path.startsWith("/api/") ? {method:"POST",body:"{}"} : {});
    assert.equal(worker.fetch(request, env), request, path);
  }
});
