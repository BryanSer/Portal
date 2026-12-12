(function () {
  "use strict";
  var core = window.SameDreamMigration;
  if (!core || window.location.origin !== core.OLD_ORIGIN || window.top !== window.self) return;
  try {
    if (!Object.keys(core.readSnapshot(window.localStorage).values).length) return;
  } catch (_) { return; }
  var host = document.querySelector("[data-dream-migration-notice]") || document.querySelector("main");
  if (!host || document.getElementById("dream-migration-notice")) return;
  var note = document.createElement("aside");
  note.id = "dream-migration-notice";
  note.className = "dream-migration-notice";
  note.setAttribute("aria-label", "同梦本机进度迁移");
  var text = document.createElement("span");
  text.textContent = "本机留有同梦进度，可迁往新站。";
  var link = document.createElement("a");
  link.href = "/migrate/";
  link.textContent = "迁移进度";
  var close = document.createElement("button");
  close.type = "button";
  close.textContent = "×";
  close.setAttribute("aria-label", "关闭迁移提示");
  close.addEventListener("click", function () { note.remove(); });
  note.append(text, link, close);
  host.prepend(note);
})();
