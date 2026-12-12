const test = require("node:test");
const assert = require("node:assert/strict");

test("both games share room code conventions and keep game-specific response headers", async () => {
  const { generateCode, responses } = await import("../platform/worker/rooms.ts");
  assert.match(generateCode(6), /^[A-HJ-NP-Z2-9]{6}$/);
  assert.match(generateCode(4), /^[A-HJ-NP-Z2-9]{4}$/);
  const dream = responses();
  const nana = responses("Content-Type, Authorization, X-Nana-Client");
  assert.equal(dream.CORS_HEADERS["access-control-allow-headers"], "Content-Type, Authorization");
  const response = nana.jsonResponse({test: true}, 201, {"cache-control": "no-store"});
  assert.equal(response.status, 201);
  assert.equal(response.headers.get("cache-control"), "no-store");
  assert.match(response.headers.get("access-control-allow-headers"), /X-Nana-Client/);
  assert.deepEqual(await response.json(), {test:true});
});
