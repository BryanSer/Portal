(function () {
  "use strict";
  var core = window.SameDreamMigration;
  var status = document.getElementById("migration-status");
  var start = document.getElementById("migration-start");
  var summary = document.getElementById("migration-summary");
  if (!core) { status.textContent = "迁移工具未加载，请稍后重新打开。"; return; }
  if (window.location.origin !== core.OLD_ORIGIN || window.top !== window.self) {
    status.textContent = "迁移会在正式门户启用，当前页面不会读取或转移本机进度。";
    return;
  }

  var target = null;
  var pending = null;
  var nonce = null;
  var timeout = null;
  var sent = false;

  function checkLocalData() {
    try {
      var snapshot = core.readSnapshot(window.localStorage);
      summary.replaceChildren();
      core.FIELDS.forEach(function (field) {
        if (!Object.prototype.hasOwnProperty.call(snapshot.values, field.id)) return;
        var item = document.createElement("li");
        item.textContent = field.label + " · " + core.inspect(field.id, snapshot.values[field.id]).detail;
        summary.appendChild(item);
      });
      var found = Object.keys(snapshot.values).length > 0;
      summary.hidden = !found;
      start.disabled = !found;
      status.textContent = found ? "找到本机进度，点击后会打开新站核对。" : "本机没有可迁移的同梦进度，可直接进入新站。";
      if (snapshot.ignored) status.textContent += " 部分旧记录无法识别，已保留在原站。";
      return found ? snapshot.values : null;
    } catch (_) {
      start.disabled = true;
      status.textContent = "浏览器暂时无法读取本机存储，请允许此站点使用本机存储后重试。";
      return null;
    }
  }

  start.addEventListener("click", function () {
    pending = checkLocalData();
    if (!pending) return;
    sent = false;
    nonce = null;
    try {
      target = window.open(core.NEW_ORIGIN + "/migrate-receive", "_blank", "popup,width=620,height=760");
    } catch (_) { target = null; }
    if (!target) {
      pending = null;
      status.textContent = "新窗口被浏览器拦截，请允许弹出窗口后再点一次。";
      return;
    }
    start.disabled = true;
    status.textContent = "正在连接新站，请保留此页面。";
    window.clearTimeout(timeout);
    timeout = window.setTimeout(function () {
      pending = null;
      target = null;
      start.disabled = false;
      status.textContent = "连接已结束，旧站进度仍保留。需要时可重新打开新站。";
    }, 120000);
  });

  window.addEventListener("message", function (event) {
    if (!target) return;
    if (!sent && pending && core.trustedMessage(event, core.NEW_ORIGIN, target, "ready")) {
      nonce = event.data.nonce;
      target.postMessage({ protocol: core.PROTOCOL, type: "offer", nonce: nonce, values: pending }, core.NEW_ORIGIN);
      sent = true;
      pending = null;
      return;
    }
    if (sent && core.trustedMessage(event, core.NEW_ORIGIN, target, "received", nonce)) {
      window.clearTimeout(timeout);
      status.textContent = "已连接新站，请在新窗口核对内容并确认迁移。旧站进度会保留。";
    }
    if (sent && core.trustedMessage(event, core.NEW_ORIGIN, target, "complete", nonce)) {
      window.clearTimeout(timeout);
      target = null;
      pending = null;
      start.disabled = false;
      status.textContent = "新站已完成迁移。旧站进度仍保留，可回到新窗口开始游戏。";
    }
  });

  window.addEventListener("pagehide", function () {
    pending = null;
    target = null;
    window.clearTimeout(timeout);
  });
  checkLocalData();
})();
