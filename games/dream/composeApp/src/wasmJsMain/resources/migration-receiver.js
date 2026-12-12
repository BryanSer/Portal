(function () {
  "use strict";
  var core = window.SameDreamMigration;
  var status = document.getElementById("migration-status");
  var form = document.getElementById("migration-form");
  var choices = document.getElementById("migration-choices");
  var confirm = document.getElementById("migration-confirm");
  var retry = document.getElementById("migration-retry");
  if (!core) { status.textContent = "迁移工具未加载，请稍后重新打开。"; return; }
  if (window.location.origin !== core.NEW_ORIGIN || window.top !== window.self) {
    status.textContent = "当前页面未启用迁移，不会改动本机进度。";
    return;
  }
  var source = window.opener;
  if (!source) {
    status.textContent = "请从门户的迁移页面打开此窗口。";
    retry.hidden = false;
    return;
  }

  var nonce;
  try { nonce = core.makeNonce(window.crypto); } catch (_) {
    status.textContent = "浏览器无法建立本机迁移连接，请换用支持安全连接的浏览器。";
    retry.hidden = false;
    return;
  }
  var incoming = null;
  var baseline = {};
  var timer;
  var ticks = 0;

  function send(type) {
    if (source && !source.closed) source.postMessage({ protocol: core.PROTOCOL, type: type, nonce: nonce }, core.OLD_ORIGIN);
  }

  function renderChoices() {
    var rows = core.rowsFor(window.localStorage, incoming);
    choices.querySelectorAll(".choice").forEach(function (element) { element.remove(); });
    baseline = {};
    rows.forEach(function (row) {
      baseline[row.id] = row.current;
      var label = document.createElement("label");
      label.className = "choice" + (row.state === "conflict" ? " conflict" : "");
      var input = document.createElement("input");
      input.type = "checkbox";
      input.name = "migration-field";
      input.value = row.id;
      input.checked = row.state === "empty";
      input.disabled = row.state === "same";
      var title = document.createElement("strong");
      title.textContent = row.state === "conflict" ? "用旧站内容替换新站的" + row.label : row.label;
      var detail = document.createElement("small");
      detail.textContent = "旧站 · " + row.incomingDetail;
      var state = document.createElement("small");
      if (row.state === "same") state.textContent = "新站已有相同内容，无需迁移";
      else if (row.state === "conflict") {
        state.textContent = "新站 · " + row.currentDetail + "。选中后会覆盖这一项的全部内容。";
        state.className = "warning";
      } else state.textContent = "新站暂无此项内容";
      label.append(input, title, detail, state);
      choices.appendChild(label);
    });
    form.hidden = false;
    updateButton();
    return rows;
  }

  function selectedIds() {
    return Array.from(choices.querySelectorAll("input:checked")).map(function (input) { return input.value; });
  }

  function updateButton() {
    confirm.disabled = !selectedIds().length;
  }
  choices.addEventListener("change", updateButton);

  window.addEventListener("message", function (event) {
    if (incoming || !core.trustedMessage(event, core.OLD_ORIGIN, source, "offer", nonce)) return;
    try {
      incoming = core.validateValues(event.data.values);
      var rows = renderChoices();
      window.clearInterval(timer);
      send("received");
      status.textContent = rows.every(function (row) { return row.state === "same"; }) ?
        "新站已有相同进度，可以直接进入游戏。" : "请核对所选内容，再确认迁移。";
    } catch (_) {
      incoming = null;
      window.clearInterval(timer);
      status.textContent = "无法读取迁移内容或新站存储，未写入任何进度。请重新打开迁移页面。";
      retry.hidden = false;
    }
  });

  form.addEventListener("submit", function (event) {
    event.preventDefault();
    if (!incoming) return;
    confirm.disabled = true;
    var result;
    try { result = core.applyValues(window.localStorage, incoming, selectedIds(), baseline); }
    catch (_) { result = { ok: false, error: "storage-unavailable" }; }
    if (result.ok) {
      send("complete");
      status.textContent = result.imported ? "迁移完成，可以进入同梦了。旧站进度仍保留。" : "没有选择迁移内容，新站进度保持原样。";
      form.hidden = true;
      incoming = null;
      source = null;
      window.opener = null;
      return;
    }
    if (result.error === "changed") {
      try { renderChoices(); } catch (_) { form.hidden = true; retry.hidden = false; }
      status.textContent = "新站进度刚刚有更新，请重新核对选择后再迁移。";
      return;
    }
    status.textContent = result.partial ? "迁移未完成，部分项目可能已写入。旧站内容仍保留，请检查新站存储空间后重新迁移。" :
      "迁移未完成，新站进度未改变。请检查浏览器存储空间和权限后重试。";
    updateButton();
  });

  timer = window.setInterval(function () {
    if (++ticks > 120 || !source || source.closed) {
      window.clearInterval(timer);
      status.textContent = "连接已结束。请回到门户重新打开迁移，原有进度会保留。";
      retry.hidden = false;
      return;
    }
    send("ready");
  }, 500);
  send("ready");
  window.addEventListener("pagehide", function () {
    window.clearInterval(timer);
    incoming = null;
    source = null;
  });
})();
