"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const { webcrypto } = require("node:crypto");

const root = path.resolve(__dirname, "..");
const resources = path.join(root, "games/dream/composeApp/src/wasmJsMain/resources");
const portal = path.join(root, "apps/portal/migrate");
const core = require(path.join(resources, "migration-core.js"));
const fields = Object.fromEntries(core.FIELDS.map(field => [field.id, field]));
const level = JSON.stringify({
  schemaVersion: 1,
  meta: { levelId: "local_abc", title: "我的小屋" },
  players: [{ conditions: [{ id: "a" }] }, { conditions: [{ id: "b" }] }]
});
const incoming = {
  draft: level,
  levels: "[" + level + "]",
  tutorial: "1",
  editKeys: JSON.stringify({ "LV-ABCD": "local-edit-permission" })
};
const nonce = "a".repeat(64);

class Storage {
  constructor(values = {}) { this.values = new Map(Object.entries(values)); this.writes = []; }
  getItem(key) { return this.values.has(key) ? this.values.get(key) : null; }
  setItem(key, value) {
    if (this.failWrite && this.failWrite(key, value)) throw new Error("quota");
    this.values.set(key, String(value));
    this.writes.push([key, value]);
  }
  removeItem(key) {
    if (this.failRemove) throw new Error("blocked");
    this.values.delete(key);
    this.writes.push([key, null]);
  }
}

function stored(values) {
  return Object.fromEntries(Object.entries(values).map(([id, value]) => [fields[id].key, value]));
}

function baseline(storage, values = incoming) {
  return Object.fromEntries(core.rowsFor(storage, values).map(row => [row.id, row.current]));
}

class Element {
  constructor(tag = "div") {
    this.tag = tag; this.children = []; this.listeners = {}; this.attributes = {};
    this.textContent = ""; this.hidden = false; this.disabled = false; this.checked = false;
  }
  append(...items) { items.forEach(item => this.appendChild(item)); }
  appendChild(item) { this.children.push(item); item.parent = this; return item; }
  prepend(item) { this.children.unshift(item); item.parent = this; }
  replaceChildren() { this.children = []; }
  remove() { if (this.parent) this.parent.children = this.parent.children.filter(item => item !== this); }
  setAttribute(key, value) { this.attributes[key] = value; }
  addEventListener(name, handler) { (this.listeners[name] ||= []).push(handler); }
  emit(name, data = {}) { (this.listeners[name] || []).forEach(handler => handler(data)); }
  querySelectorAll(selector) {
    const all = this.children.flatMap(item => [item, ...item.querySelectorAll("*")]);
    if (selector === ".choice") return all.filter(item => String(item.className).split(" ").includes("choice"));
    if (selector === "input:checked") return all.filter(item => item.tag === "input" && item.checked);
    return all;
  }
}

function browser(origin, storage = new Storage()) {
  const ids = Object.fromEntries([
    "migration-status", "migration-start", "migration-summary", "migration-form", "migration-choices", "migration-confirm", "migration-retry"
  ].map(id => [id, new Element()]));
  ids["migration-start"].disabled = true;
  ids["migration-form"].hidden = true;
  ids["migration-retry"].hidden = true;
  const main = new Element("main");
  const document = {
    getElementById: id => ids[id] || main.querySelectorAll("*").find(item => item.id === id) || null,
    querySelector: selector => selector === "main" ? main : null,
    createElement: tag => new Element(tag)
  };
  const listeners = {};
  const timers = new Map();
  let timerId = 0;
  const window = {
    SameDreamMigration: core,
    location: { origin }, localStorage: storage, crypto: webcrypto, opener: null,
    addEventListener: (type, handler) => { (listeners[type] ||= []).push(handler); },
    setTimeout: handler => { timers.set(++timerId, handler); return timerId; },
    clearTimeout: id => timers.delete(id),
    setInterval: handler => { timers.set(++timerId, handler); return timerId; },
    clearInterval: id => timers.delete(id),
    open: () => null
  };
  window.self = window;
  window.top = window;
  return {
    window, document, ids, main, storage, timers,
    run: file => vm.runInNewContext(fs.readFileSync(file, "utf8"), { window, document }, { filename: file }),
    message: event => (listeners.message || []).forEach(handler => handler(event))
  };
}

function protocolMessage(type, values) {
  return { protocol: core.PROTOCOL, type, nonce, ...values };
}

test("reads only four known local keys and leaves source data untouched", () => {
  const source = new Storage({ ...stored(incoming), unrelated_login: "never-transfer" });
  assert.deepEqual(core.readSnapshot(source), { values: incoming, ignored: 0 });
  assert.deepEqual(source.writes, []);
});

test("ignores corrupt and empty old records", () => {
  const source = new Storage(stored({ draft: "{bad", levels: "[]", tutorial: "0", editKeys: "{}" }));
  assert.deepEqual(core.readSnapshot(source), { values: {}, ignored: 2 });
});

test("rejects unknown, empty, oversized or malformed payloads", () => {
  for (const values of [null, {}, { cookie: "x" }, { tutorial: "0" }, { levels: "[]" }, { draft: "x".repeat(2 * 1024 * 1024 + 1) }, { editKeys: '{"__proto__":"x"}' }]) {
    assert.throws(() => core.validateValues(values), /invalid-data/);
  }
});

test("imports the selected known keys without changing unrelated data", () => {
  const target = new Storage({ untouched: "keep" });
  assert.deepEqual(core.applyValues(target, incoming, Object.keys(incoming), baseline(target)), { ok: true, imported: 4 });
  assert.deepEqual(core.readSnapshot(target).values, incoming);
  assert.equal(target.getItem("untouched"), "keep");
});

test("classifies existing data as a conflict and identical data as already present", () => {
  const target = new Storage(stored({ draft: level.replace("我的小屋", "新站小屋"), tutorial: "1" }));
  const rows = core.rowsFor(target, incoming);
  assert.equal(rows.find(row => row.id === "draft").state, "conflict");
  assert.equal(rows.find(row => row.id === "tutorial").state, "same");
  assert.equal(rows.find(row => row.id === "levels").state, "empty");
});

test("never writes an unselected conflict", () => {
  const newDraft = level.replace("我的小屋", "新站小屋");
  const target = new Storage(stored({ draft: newDraft }));
  const result = core.applyValues(target, incoming, ["tutorial"], baseline(target));
  assert.equal(result.ok, true);
  assert.equal(target.getItem(fields.draft.key), newDraft);
  assert.equal(target.getItem(fields.tutorial.key), "1");
});

test("allows an explicitly selected replacement", () => {
  const target = new Storage(stored({ draft: level.replace("我的小屋", "新站小屋") }));
  assert.equal(core.applyValues(target, incoming, ["draft"], baseline(target)).ok, true);
  assert.equal(target.getItem(fields.draft.key), level);
});

test("aborts before writes if another tab changed the reviewed contents", () => {
  const target = new Storage();
  const reviewed = baseline(target);
  target.setItem(fields.draft.key, "new-tab-content");
  target.writes = [];
  assert.deepEqual(core.applyValues(target, incoming, ["draft", "tutorial"], reviewed), { ok: false, error: "changed" });
  assert.deepEqual(target.writes, []);
});

test("rejects arbitrary selections and missing baselines without writes", () => {
  const target = new Storage();
  for (const selected of [["cookie"], ["draft", "draft"], ["draft"]]) {
    assert.equal(core.applyValues(target, incoming, selected, {}).ok, false);
  }
  assert.deepEqual(target.writes, []);
});

test("rolls back earlier writes when the browser rejects a later write", () => {
  const oldDraft = level.replace("我的小屋", "新站小屋");
  const target = new Storage(stored({ draft: oldDraft }));
  target.failWrite = key => key === fields.levels.key;
  assert.deepEqual(core.applyValues(target, incoming, ["draft", "levels"], baseline(target)), { ok: false, error: "storage-full", partial: false });
  assert.equal(target.getItem(fields.draft.key), oldDraft);
  assert.equal(target.getItem(fields.levels.key), null);
});

test("reports partial state if rollback is also refused", () => {
  const target = new Storage();
  target.failWrite = key => key === fields.levels.key;
  target.failRemove = true;
  const result = core.applyValues(target, incoming, ["draft", "levels"], baseline(target));
  assert.equal(result.ok, false);
  assert.equal(result.partial, true);
});

test("requires the exact origin, window, protocol and nonce", () => {
  const source = {};
  const event = { origin: core.OLD_ORIGIN, source, data: protocolMessage("offer", { values: incoming }) };
  assert.equal(core.trustedMessage(event, core.OLD_ORIGIN, source, "offer", nonce), true);
  for (const altered of [
    { ...event, origin: "https://samedream.app.example.org" },
    { ...event, source: {} },
    { ...event, data: { ...event.data, nonce: "b".repeat(64) } },
    { ...event, data: { ...event.data, protocol: "other" } },
    { ...event, data: { ...event.data, type: "other" } }
  ]) assert.equal(core.trustedMessage(altered, core.OLD_ORIGIN, source, "offer", nonce), false);
});

test("creates a cryptographically random valid challenge", () => {
  const first = core.makeNonce(webcrypto);
  assert.equal(core.validNonce(first), true);
  assert.notEqual(first, core.makeNonce(webcrypto));
});

test("the exporter requires a player click and a trusted new window before sending data", () => {
  const source = browser(core.OLD_ORIGIN, new Storage({ ...stored(incoming), secret: "do-not-send" }));
  const sent = [];
  const popup = { postMessage: (data, origin) => sent.push({ data, origin }) };
  let opened;
  source.window.open = url => { opened = url; return popup; };
  source.run(path.join(portal, "export.js"));
  assert.equal(opened, undefined);
  assert.deepEqual(sent, []);
  source.ids["migration-start"].emit("click");
  assert.equal(opened, "https://dream.samedream.app/migrate-receive");
  assert.equal(opened.includes("?"), false);
  source.message({ origin: core.NEW_ORIGIN, source: {}, data: protocolMessage("ready") });
  source.message({ origin: "https://evil.invalid", source: popup, data: protocolMessage("ready") });
  assert.deepEqual(sent, []);
  source.message({ origin: core.NEW_ORIGIN, source: popup, data: protocolMessage("ready") });
  assert.equal(sent.length, 1);
  assert.equal(sent[0].origin, core.NEW_ORIGIN);
  assert.deepEqual(sent[0].data.values, incoming);
  assert.deepEqual(source.storage.writes, []);
});

test("preview origins never read or transfer local data", () => {
  const state = browser("http://localhost:8787");
  state.storage.getItem = () => { throw new Error("must not read"); };
  state.run(path.join(portal, "export.js"));
  assert.equal(state.ids["migration-start"].disabled, true);
  assert.match(state.ids["migration-status"].textContent, /当前页面不会读取/);
});

test("a blocked or refused popup leaves source data untouched and can be retried", () => {
  const state = browser(core.OLD_ORIGIN, new Storage(stored({ tutorial: "1" })));
  state.window.open = () => { throw new Error("popup blocked"); };
  state.run(path.join(portal, "export.js"));
  state.ids["migration-start"].emit("click");
  assert.equal(state.ids["migration-start"].disabled, false);
  assert.match(state.ids["migration-status"].textContent, /拦截/);
  assert.deepEqual(state.storage.writes, []);
});

test("receiver stages trusted data until confirmation and leaves conflicts unchecked", () => {
  const existing = level.replace("我的小屋", "新站小屋");
  const target = browser(core.NEW_ORIGIN, new Storage(stored({ draft: existing })));
  const messages = [];
  const opener = { closed: false, postMessage: (data, origin) => messages.push({ data, origin }) };
  target.window.opener = opener;
  target.run(path.join(resources, "migration-receiver.js"));
  const challenge = messages[0].data.nonce;
  const offer = { protocol: core.PROTOCOL, type: "offer", nonce: challenge, values: incoming };
  target.message({ origin: core.OLD_ORIGIN, source: {}, data: offer });
  target.message({ origin: "https://evil.invalid", source: opener, data: offer });
  target.message({ origin: core.OLD_ORIGIN, source: opener, data: { ...offer, nonce } });
  assert.equal(target.ids["migration-form"].hidden, true);
  target.message({ origin: core.OLD_ORIGIN, source: opener, data: offer });
  assert.equal(target.ids["migration-form"].hidden, false);
  assert.deepEqual(target.storage.writes, []);
  const inputs = target.ids["migration-choices"].querySelectorAll("*").filter(item => item.tag === "input");
  assert.equal(inputs.find(input => input.value === "draft").checked, false);
  assert.equal(inputs.find(input => input.value === "tutorial").checked, true);
  target.ids["migration-form"].emit("submit", { preventDefault() {} });
  assert.equal(target.storage.getItem(fields.draft.key), existing);
  assert.equal(target.storage.getItem(fields.tutorial.key), "1");
  assert.equal(target.window.opener, null);
  assert.equal(messages.at(-1).data.type, "complete");
  assert.equal(messages.every(message => message.origin === core.OLD_ORIGIN), true);
});

test("receiver refuses iframe or wrong-origin operation without reading storage", () => {
  for (const origin of [core.NEW_ORIGIN, "https://preview.invalid"]) {
    const state = browser(origin);
    if (origin === core.NEW_ORIGIN) state.window.top = {};
    state.storage.getItem = () => { throw new Error("must not read"); };
    state.run(path.join(resources, "migration-receiver.js"));
    assert.equal(state.ids["migration-form"].hidden, true);
    assert.deepEqual(state.storage.writes, []);
  }
});

test("receiver reports revoked storage permission without an unhandled write", () => {
  const target = browser(core.NEW_ORIGIN);
  const messages = [];
  const opener = { closed: false, postMessage: data => messages.push(data) };
  target.window.opener = opener;
  target.run(path.join(resources, "migration-receiver.js"));
  target.message({ origin: core.OLD_ORIGIN, source: opener, data: {
    protocol: core.PROTOCOL, type: "offer", nonce: messages[0].nonce, values: { tutorial: "1" }
  } });
  Object.defineProperty(target.window, "localStorage", { get() { throw new Error("denied"); } });
  assert.doesNotThrow(() => target.ids["migration-form"].emit("submit", { preventDefault() {} }));
  assert.match(target.ids["migration-status"].textContent, /迁移未完成/);
  assert.deepEqual(target.storage.writes, []);
});

test("portal only shows the notice when known valid old progress exists", () => {
  const empty = browser(core.OLD_ORIGIN, new Storage({ unknown: "do-not-read" }));
  empty.run(path.join(portal, "notice.js"));
  assert.equal(empty.main.children.length, 0);
  const valid = browser(core.OLD_ORIGIN, new Storage(stored({ tutorial: "1" })));
  valid.run(path.join(portal, "notice.js"));
  assert.equal(valid.main.children.length, 1);
  assert.equal(valid.main.children[0].children.find(item => item.tag === "a").href, "/migrate/");
  assert.deepEqual(valid.storage.writes, []);
  valid.main.children[0].children.find(item => item.tag === "button").emit("click");
  assert.equal(valid.main.children.length, 0);
});

test("portal preview does not inspect old local progress", () => {
  const state = browser("https://preview.invalid");
  state.storage.getItem = () => { throw new Error("must not read"); };
  assert.doesNotThrow(() => state.run(path.join(portal, "notice.js")));
  assert.equal(state.main.children.length, 0);
});

test("migration pages block network connections and contain no analytics", () => {
  for (const file of [path.join(portal, "index.html"), path.join(resources, "migrate-receive.html")]) {
    const html = fs.readFileSync(file, "utf8");
    assert.match(html, /connect-src 'none'/);
    assert.match(html, /name="referrer" content="no-referrer"/);
    assert.doesNotMatch(html, /analytics|googletag|beacon/i);
  }
  for (const file of [path.join(portal, "export.js"), path.join(resources, "migration-receiver.js")]) {
    assert.doesNotMatch(fs.readFileSync(file, "utf8"), /\bfetch\s*\(|XMLHttpRequest|sendBeacon|location\.hash|location\.search/);
  }
});
