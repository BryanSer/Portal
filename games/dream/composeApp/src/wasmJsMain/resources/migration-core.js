(function (root, factory) {
  "use strict";
  var api = factory();
  if (typeof module === "object" && module.exports) module.exports = api;
  else root.SameDreamMigration = api;
})(typeof globalThis !== "undefined" ? globalThis : this, function () {
  "use strict";

  var OLD_ORIGIN = "https://samedream.app";
  var NEW_ORIGIN = "https://dream.samedream.app";
  var PROTOCOL = "samedream-local-migration-v1";
  var MAX_VALUE_LENGTH = 2 * 1024 * 1024;
  var MAX_TOTAL_LENGTH = 4 * 1024 * 1024;
  var FIELDS = Object.freeze([
    Object.freeze({ id: "draft", key: "samedream_studio_draft_v1", label: "工坊草稿" }),
    Object.freeze({ id: "levels", key: "samedream_my_custom_levels_v1", label: "自制关卡" }),
    Object.freeze({ id: "tutorial", key: "samedream_tutorial_done_v1", label: "教程进度" }),
    Object.freeze({ id: "editKeys", key: "samedream_community_edit_keys_v1", label: "社区编辑权限" })
  ]);

  function object(value) {
    return value !== null && Object.prototype.toString.call(value) === "[object Object]";
  }

  function hasOwn(value, key) {
    return Object.prototype.hasOwnProperty.call(value, key);
  }

  function isLevel(value) {
    return object(value) && (value.schemaVersion === undefined || value.schemaVersion === 1) &&
      object(value.meta) && typeof value.meta.levelId === "string" &&
      typeof value.meta.title === "string" && value.meta.title.trim().length > 0 &&
      Array.isArray(value.players) && value.players.length >= 2 && value.players.length <= 4 &&
      value.players.every(function (seat) {
        return object(seat) && Array.isArray(seat.conditions) && seat.conditions.length > 0;
      });
  }

  function inspect(id, raw) {
    if (raw === null || raw === undefined || raw === "") return { present: false, valid: true, detail: "无内容" };
    if (typeof raw !== "string" || raw.length > MAX_VALUE_LENGTH) return { present: true, valid: false };
    if (id === "tutorial") return { present: true, valid: raw === "1", detail: "已完成教程" };
    var value;
    try { value = JSON.parse(raw); } catch (_) { return { present: true, valid: false }; }
    if (id === "draft") return { present: true, valid: isLevel(value), detail: "1 份草稿" };
    if (id === "levels") {
      var validLevels = Array.isArray(value) && value.length <= 24 && value.every(isLevel);
      return { present: validLevels ? value.length > 0 : true, valid: validLevels, detail: validLevels ? value.length + " 个关卡" : "" };
    }
    if (id === "editKeys") {
      var entries = object(value) ? Object.keys(value) : null;
      var validKeys = entries !== null && entries.length <= 5000 && entries.every(function (key) {
        return /^[A-Za-z0-9-]{4,12}$/.test(key) && typeof value[key] === "string" && value[key].length > 0 && value[key].length <= 512;
      });
      return { present: validKeys ? entries.length > 0 : true, valid: validKeys, detail: validKeys ? entries.length + " 个关卡的编辑权限" : "" };
    }
    return { present: true, valid: false };
  }

  function readSnapshot(storage) {
    var values = {};
    var ignored = 0;
    FIELDS.forEach(function (field) {
      var raw = storage.getItem(field.key);
      var info = inspect(field.id, raw);
      if (info.present && info.valid) values[field.id] = raw;
      else if (info.present) ignored += 1;
    });
    return { values: values, ignored: ignored };
  }

  function validateValues(values) {
    if (!object(values)) throw new Error("invalid-data");
    var ids = Object.keys(values);
    if (!ids.length || ids.some(function (id) { return !FIELDS.some(function (field) { return field.id === id; }); })) {
      throw new Error("invalid-data");
    }
    var total = 0;
    var clean = {};
    ids.forEach(function (id) {
      var info = inspect(id, values[id]);
      if (!info.present || !info.valid) throw new Error("invalid-data");
      total += values[id].length;
      if (total > MAX_TOTAL_LENGTH) throw new Error("invalid-data");
      clean[id] = values[id];
    });
    return clean;
  }

  function rowsFor(storage, incoming) {
    var values = validateValues(incoming);
    return FIELDS.filter(function (field) { return hasOwn(values, field.id); }).map(function (field) {
      var current = storage.getItem(field.key);
      var info = inspect(field.id, current);
      return {
        id: field.id,
        key: field.key,
        label: field.label,
        incomingDetail: inspect(field.id, values[field.id]).detail,
        currentDetail: info.valid ? info.detail : "已有内容",
        current: current,
        state: current === values[field.id] ? "same" : (!info.present ? "empty" : "conflict")
      };
    });
  }

  // The baseline is captured when the player reviews the choices. A new write in
  // another game tab requires another review before anything can be replaced.
  function applyValues(storage, incoming, selected, baseline) {
    var values;
    try { values = validateValues(incoming); } catch (_) { return { ok: false, error: "invalid-data" }; }
    if (!Array.isArray(selected) || !object(baseline) || selected.some(function (id, i) {
      return !hasOwn(values, id) || selected.indexOf(id) !== i || !hasOwn(baseline, id);
    })) return { ok: false, error: "invalid-selection" };
    if (!selected.length) return { ok: true, imported: 0 };
    var fields = FIELDS.filter(function (field) { return selected.indexOf(field.id) !== -1; });
    try {
      if (fields.some(function (field) { return storage.getItem(field.key) !== baseline[field.id]; })) {
        return { ok: false, error: "changed" };
      }
    } catch (_) { return { ok: false, error: "storage-unavailable" }; }
    var written = [];
    try {
      fields.forEach(function (field) {
        if (baseline[field.id] !== values[field.id]) {
          storage.setItem(field.key, values[field.id]);
          written.push(field);
        }
      });
      return { ok: true, imported: written.length };
    } catch (_) {
      var rollbackFailed = false;
      written.reverse().forEach(function (field) {
        try {
          if (storage.getItem(field.key) !== values[field.id]) { rollbackFailed = true; return; }
          if (baseline[field.id] === null) storage.removeItem(field.key);
          else storage.setItem(field.key, baseline[field.id]);
        } catch (_) { rollbackFailed = true; }
      });
      return { ok: false, error: "storage-full", partial: rollbackFailed };
    }
  }

  function validNonce(nonce) {
    return typeof nonce === "string" && /^[a-f0-9]{64}$/.test(nonce);
  }

  function makeNonce(crypto) {
    var bytes = new Uint8Array(32);
    crypto.getRandomValues(bytes);
    return Array.from(bytes, function (byte) { return byte.toString(16).padStart(2, "0"); }).join("");
  }

  function trustedMessage(event, origin, source, type, nonce) {
    var data = event && event.data;
    return !!source && event.origin === origin && event.source === source && object(data) &&
      data.protocol === PROTOCOL && data.type === type && validNonce(data.nonce) &&
      (nonce === undefined || nonce === data.nonce);
  }

  return Object.freeze({
    OLD_ORIGIN: OLD_ORIGIN, NEW_ORIGIN: NEW_ORIGIN, PROTOCOL: PROTOCOL, FIELDS: FIELDS,
    inspect: inspect, readSnapshot: readSnapshot, validateValues: validateValues,
    rowsFor: rowsFor, applyValues: applyValues, makeNonce: makeNonce,
    validNonce: validNonce, trustedMessage: trustedMessage
  });
});
