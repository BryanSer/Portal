// Exercise the real origin checks and browser popup. Every request is served from disk.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");
const path = require("node:path");

const portal = "https://samedream.app";
const dream = "https://dream.samedream.app";
const assets = new URL(process.env.SMOKE_ASSETS_ORIGIN || "https://assets.samedream.app").origin;
const root = path.resolve(__dirname, "..");
const fixtures = {
  [portal]: path.join(root, "deploy/portal/public"),
  [dream]: path.join(root, "games/dream/deploy/cloudflare-web/public"),
};

async function main() {
  const chromePath = process.env.SMOKE_CHROME_PATH;
  const browser = await chromium.launch(chromePath ? { executablePath: chromePath } : { channel: "chrome" });
  try {
    const context = await browser.newContext({ serviceWorkers: "block" });
    const failures = [];
    const attempts = [];
    context.setDefaultTimeout(12000);
    context.on("page", page => page.on("pageerror", error => failures.push(error.message)));
    await context.route("**/*", async route => {
      const request = route.request();
      const { origin, pathname, search } = new URL(request.url());
      if (origin === assets && request.method() === "GET" && /^\/(skiko|fonts)\//.test(pathname)) {
        attempts.push(pathname);
        return route.abort("failed"); // Speculative loading must never block navigation.
      }
      if (!(origin in fixtures) || request.method() !== "GET" || search.includes("local-progress")) {
        failures.push("Unexpected request outside the local test fixtures");
        return route.abort();
      }
      if (origin === dream && pathname === "/") {
        return route.fulfill({ contentType: "text/html", body: "<title>Dream fixture</title>" });
      }
      const filename = pathname.endsWith("/") ? pathname + "index.html" :
        pathname === "/migrate-receive" ? pathname + ".html" : pathname;
      const file = path.resolve(fixtures[origin], "." + filename);
      assert.ok(file.startsWith(fixtures[origin] + path.sep));
      await route.fulfill({ path: file });
    });
    for (const connection of [{saveData:true, effectiveType:"4g"}, {effectiveType:"2g"}, {effectiveType:"3g"}]) {
      const limited = await context.newPage();
      await limited.addInitScript(network => {
        Object.defineProperty(navigator, "connection", {value:network});
      }, connection);
      await limited.goto(portal);
      await limited.waitForLoadState("networkidle");
      assert.equal(await limited.locator(".game").count(), 2);
      assert.equal(attempts.length, 0, "Skip speculative downloads on constrained networks");
      await limited.close();
    }
    const page = await context.newPage();
    await page.addInitScript(() => {
      Object.defineProperty(navigator, "connection", {value:{saveData:false, effectiveType:"4g"}});
    });
    await page.goto(portal);
    await page.waitForLoadState("networkidle");
    assert.equal(attempts.length, 2, "Try the shared assets on a normal connection");
    assert.deepEqual(await page.locator(".game").evaluateAll(links => links.map(link => link.href)),
      [dream + "/", "https://nana.samedream.app/"]);
    assert.equal(await page.locator("#dream-migration-notice").count(), 0);
    for (const width of [320, 390, 768, 1366]) {
      await page.setViewportSize({ width, height: 840 });
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), width);
      assert.equal(await page.evaluate(() => [...document.images].every(img => img.naturalWidth > 0)), true);
    }
    await page.locator("#dream").click();
    await page.waitForURL(dream + "/");
    for (const hash of ["#/join/ABC123", "#/import?d=a_b-+=/", "#/level/LV-ABCD"]) {
      await page.goto(portal + "/?lang=zh" + hash, { waitUntil: "commit" });
      await page.waitForURL(dream + "/?lang=zh" + hash);
    }
    assert.equal(attempts.length, 2, "Legacy links must skip warming the portal cache");
    console.log("PASS data saver, slow networks, failed downloads, portal links, four layouts and legacy forwards");

    const tutorial = "samedream_tutorial_done_v1";
    const levels = "samedream_my_custom_levels_v1";
    const original = JSON.stringify([{meta:{levelId:"test",title:"local-progress"},
      players:[{conditions:[{}]}, {conditions:[{}]}]}]);
    await page.evaluate(key => localStorage.setItem(key, "new-station-progress"), tutorial);
    await page.goto(portal);
    await page.evaluate(([a,b,value]) => {
      localStorage.setItem(a,"1");
      localStorage.setItem(b,value);
    }, [tutorial, levels, original]);
    await page.reload();
    await page.locator("#dream-migration-notice a").click();
    const [popup] = await Promise.all([
      page.waitForEvent("popup"),
      page.locator("#migration-start").click(),
    ]);
    await popup.locator("#migration-form").waitFor();
    assert.equal(await popup.locator('input[value="tutorial"]').isChecked(), false);
    assert.equal(await popup.locator('input[value="levels"]').isChecked(), true);
    assert.equal(await popup.evaluate(key => localStorage.getItem(key), levels), null);
    await popup.locator("#migration-confirm").click();
    await popup.locator("#migration-form").waitFor({state:"hidden"});
    assert.equal(await popup.evaluate(key => localStorage.getItem(key), levels), original);
    assert.equal(await popup.evaluate(key => localStorage.getItem(key), tutorial), "new-station-progress");
    assert.equal(await page.evaluate(key => localStorage.getItem(key), levels), original);
    assert.deepEqual(failures, []);
    console.log("PASS popup, explicit approval, conflict retention and preservation of original levels");
  } finally {
    await browser.close();
  }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
