#!/usr/bin/env node
'use strict';

// Run from any directory with `node tests/smoke.cjs` after building all assets.
// Optional settings: SMOKE_CHROME_PATH, SMOKE_TIMEOUT_MS, SMOKE_HEADFUL=1,
// and SMOKE_ASSETS_ORIGIN when a build uses a different shared assets origin.
// This test intentionally avoids Playwright request routing, which disables
// Chromium's HTTP cache. All game and shared resource bodies come from disk.

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs/promises');
const http = require('node:http');
const { gzipSync } = require('node:zlib');
const path = require('node:path');

const ROOT = path.resolve(__dirname, '..');
const timeout = Number(process.env.SMOKE_TIMEOUT_MS || 120000);
const sourceAssetsOrigin = new URL(process.env.SMOKE_ASSETS_ORIGIN || 'https://assets.samedream.app').origin;
const sourceOrigins = {
  portal: 'https://samedream.app',
  dream: 'https://dream.samedream.app',
  nana: 'https://nana.samedream.app',
  assets: sourceAssetsOrigin,
};
const hostNames = {
  portal: 'portal.samedream.test',
  dream: 'dream.samedream.test',
  nana: 'nana.samedream.test',
  assets: 'assets.samedream.test',
};
const outputDirectories = {
  portal: path.join(ROOT, 'deploy/portal/public'),
  dream: path.join(ROOT, 'games/dream/deploy/cloudflare-web/public'),
  nana: path.join(ROOT, 'games/nana/deploy/cloudflare-web/public'),
  assets: path.join(ROOT, 'deploy/assets/public'),
};
const contentTypes = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.ttf': 'font/ttf',
  '.otf': 'font/otf',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.txt': 'text/plain; charset=utf-8',
};

let browser;
let server;
let assetOrigin;
let localOrigins;
let expectedSharedUrls;
let phase = 'setup';
let failures = [];
let requests = [];
let serverTasks = new Set();
let roots;
let headerRules;
let sharedSkikoHashes;

const digest = (data) => crypto.createHash('sha256').update(data).digest('hex');
const within = (root, file) => file === root || file.startsWith(root + path.sep);
const sharedKind = (pathname) => /^\/skiko\/[^/]+\.wasm$/.test(pathname) ? 'skiko'
  : /^\/fonts\/[^/]+\.ttf$/.test(pathname) ? 'font' : null;

function fail(message) {
  failures.push(`[${phase}] ${message}`);
}

function rewriteOrigins(value) {
  for (const [kind, origin] of Object.entries(sourceOrigins)) {
    value = value.split(origin).join(localOrigins[kind])
      .split(origin.replaceAll('/', '\\/')).join(localOrigins[kind].replaceAll('/', '\\/'));
  }
  return value;
}

function globPattern(value) {
  return new RegExp('^' + value.split('*').map((part) => part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('.*') + '$');
}

async function readHeaderRules(directory) {
  let text;
  try {
    text = await fs.readFile(path.join(directory, '_headers'), 'utf8');
  } catch (error) {
    if (error.code === 'ENOENT') return [];
    throw error;
  }
  const rules = [];
  let rule;
  for (const line of text.split(/\r?\n/)) {
    if (!line.trim() || line.trimStart().startsWith('#')) continue;
    if (!/^\s/.test(line)) {
      rule = { pattern: line.trim(), values: [] };
      rules.push(rule);
      continue;
    }
    if (!rule) throw new Error(`Header without a URL pattern in ${directory}/_headers`);
    const match = line.trim().match(/^([\w!#$%&'*+.^`|~-]+):\s*(.*)$/);
    if (!match) throw new Error(`Unsupported header rule in ${directory}/_headers: ${line.trim()}`);
    rule.values.push([match[1], match[2]]);
  }
  return rules;
}

function outputHeaders(kind, pathname, origin) {
  const headers = { 'cache-control': 'no-store' };
  for (const rule of headerRules[kind]) {
    const pattern = rewriteOrigins(rule.pattern);
    const candidate = pattern.startsWith('http') ? origin + pathname : pathname;
    if (globPattern(pattern).test(candidate)) {
      for (const [name, value] of rule.values) headers[name.toLowerCase()] = rewriteOrigins(value);
    }
  }
  return headers;
}

async function listFiles(directory) {
  const files = [];
  for (const entry of await fs.readdir(directory, { withFileTypes: true })) {
    const file = path.join(directory, entry.name);
    if (entry.isDirectory()) files.push(...await listFiles(file));
    else if (entry.isFile()) files.push(file);
  }
  return files;
}

async function checkOutputs() {
  assert.ok(Number.isSafeInteger(timeout) && timeout >= 1000, 'SMOKE_TIMEOUT_MS must be an integer of at least 1000');
  roots = {};
  headerRules = {};
  for (const [kind, directory] of Object.entries(outputDirectories)) {
    try {
      roots[kind] = await fs.realpath(directory);
      assert.ok((await fs.stat(roots[kind])).isDirectory());
      if (kind !== 'assets') await fs.access(path.join(directory, 'index.html'));
    } catch (error) {
      throw new Error(`Missing production output at ${directory}. Build the integrated assets first.`, { cause: error });
    }
    headerRules[kind] = await readHeaderRules(roots[kind]);
  }
  const shared = await listFiles(roots.assets);
  const skikoFiles = shared.filter((file) => sharedKind('/' + path.relative(roots.assets, file).split(path.sep).join('/')) === 'skiko');
  const fonts = shared.filter((file) => sharedKind('/' + path.relative(roots.assets, file).split(path.sep).join('/')) === 'font');
  assert.ok(skikoFiles.length > 0, 'deploy/assets/public/skiko needs a real .wasm file');
  assert.ok(fonts.length > 0, 'deploy/assets/public/fonts needs a real .ttf file');
  sharedSkikoHashes = new Set(await Promise.all(skikoFiles.map(async (file) => digest(await fs.readFile(file)))));
}

function sendJson(response, body) {
  response.writeHead(200, { 'Content-Type': contentTypes['.json'], 'Cache-Control': 'no-store' });
  response.end(JSON.stringify(body));
}

async function serve(request, response) {
  const url = new URL(request.url, 'http://' + request.headers.host);
  const kind = Object.keys(hostNames).find((key) => hostNames[key] === url.hostname);
  const record = { phase, method: request.method, kind, pathname: url.pathname, url: url.href, status: 0 };
  requests.push(record);
  response.on('finish', () => { record.status = response.statusCode; });
  request.resume();
  if (!kind) {
    fail(`Unexpected local Host ${request.headers.host}`);
    response.writeHead(400).end();
    return;
  }
  if (url.pathname === '/favicon.ico' && kind !== 'assets') {
    response.writeHead(204).end();
    return;
  }
  if (kind !== 'assets' && /^\/api\/stats(?:\/|$)/.test(url.pathname)) {
    sendJson(response, kind === 'dream'
      ? { pageViews: 0, totalMatches: 0, agentVisits: 0 }
      : { ok: true, sitePv: 0, totalMatches: 0, onlineMatches: 0, soloMatches: 0, agentVisits: 0, updatedAt: 0 });
    return;
  }
  if (kind === 'dream' && url.pathname === '/api/levels/community' && request.method === 'GET') {
    sendJson(response, []);
    return;
  }
  if (!['GET', 'HEAD'].includes(request.method)) {
    fail(`Unexpected ${request.method} ${url.href}`);
    response.writeHead(405).end();
    return;
  }
  let pathname;
  try {
    pathname = decodeURIComponent(url.pathname);
  } catch {
    fail(`Malformed resource URL ${url.href}`);
    response.writeHead(400).end();
    return;
  }
  if (pathname.includes('\0') || pathname.includes('\\')) {
    response.writeHead(400).end();
    return;
  }
  const candidate = path.resolve(roots[kind], '.' + (pathname === '/' ? '/index.html' : pathname));
  if (!within(roots[kind], candidate)) {
    response.writeHead(403).end();
    return;
  }
  let file;
  let body;
  try {
    file = await fs.realpath(candidate);
    if (!within(roots[kind], file) || !(await fs.stat(file)).isFile()) throw new Error('Not an allowed output file');
    body = await fs.readFile(file);
  } catch (error) {
    fail(`Missing or disallowed output resource ${url.href}`);
    response.writeHead(404).end();
    return;
  }
  const extension = path.extname(file).toLowerCase();
  if (kind !== 'assets' && (/\.(ttf|otf|woff2?)$/i.test(pathname) || pathname.startsWith('/skiko/') ||
    (extension === '.wasm' && sharedSkikoHashes.has(digest(body))))) {
    fail(`Game loaded a local copy of a shared resource: ${url.href}`);
  }
  if (['.html', '.js', '.mjs', '.json'].includes(extension)) body = Buffer.from(rewriteOrigins(body.toString('utf8')));
  const headers = outputHeaders(kind, url.pathname, url.origin);
  headers['content-type'] = contentTypes[extension] || 'application/octet-stream';
  // Match compressed delivery. In particular, 8 MiB of uncompressed Skiko
  // can exceed the entry size limit of Chromium's in-memory HTTP cache.
  if (/\bgzip\b/.test(request.headers['accept-encoding'] || '') && extension !== '.png') {
    body = gzipSync(body);
    headers['content-encoding'] = 'gzip';
    headers.vary = 'Accept-Encoding';
  }
  headers['content-length'] = body.byteLength;
  headers.etag = '"' + digest(body) + '"';
  record.bytes = body.byteLength;
  record.cacheControl = headers['cache-control'];
  if (kind === 'assets' && sharedKind(pathname)) {
    if (!/max-age\s*=\s*[1-9]\d*/i.test(record.cacheControl) || /no-store|no-cache/i.test(record.cacheControl)) {
      fail(`Shared resource has no reusable browser cache rule in _headers: ${url.href} (${record.cacheControl})`);
    }
  }
  if (request.headers['if-none-match'] === headers.etag) {
    delete headers['content-length'];
    response.writeHead(304, headers).end();
    return;
  }
  response.writeHead(200, headers);
  response.end(request.method === 'HEAD' ? undefined : body);
}

async function startServer() {
  server = http.createServer((request, response) => {
    const task = serve(request, response).catch((error) => {
      fail(`Local server error: ${error.stack || error.message}`);
      if (!response.headersSent) response.writeHead(500);
      response.end();
    }).finally(() => serverTasks.delete(task));
    serverTasks.add(task);
  });
  server.requestTimeout = 30000;
  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', resolve);
  });
  const port = server.address().port;
  localOrigins = Object.fromEntries(Object.entries(hostNames).map(([kind, host]) => [kind, `http://${host}:${port}`]));
  assetOrigin = localOrigins.assets;
  return localOrigins;
}

function sharedRequests(start) {
  return requests.slice(start).filter((request) => request.kind === 'assets' &&
    request.method === 'GET' && sharedKind(request.pathname));
}

function assertDownloadedOnce(start, order) {
  const resources = sharedRequests(start);
  for (const kind of ['skiko', 'font']) {
    const matching = resources.filter((resource) => sharedKind(resource.pathname) === kind);
    assert.equal(matching.length, 1,
      `${order.join(' → ')} must reach the server exactly once for shared ${kind}; saw ${matching.length}: ` +
      matching.map((resource) => `${resource.phase} ${resource.url} [${resource.status}]`).join(', '));
    assert.equal(matching[0].status, 200, `Shared ${kind} must return a real 200 response`);
    assert.ok(matching[0].bytes > 0, `Shared ${kind} must have a real response body`);
  }
}

async function loadGame(page, game, origins) {
  console.log(`Loading ${game} at ${origins[game]}`);
  await page.goto(origins[game] + '/', { waitUntil: 'domcontentloaded', timeout });
  await waitForGame(page, game, origins);
}

async function waitForGame(page, game, origins) {
  // Compose can put the drawing canvas inside an open shadow root.
  await page.locator('#loading').waitFor({ state: 'detached', timeout });
  const canvas = page.locator('canvas:visible').first();
  await canvas.waitFor({ state: 'visible', timeout });
  assert.ok(await canvas.evaluate(node => node.width > 0 && node.height > 0));
  await page.waitForLoadState('networkidle', { timeout: Math.min(timeout, 30000) });
  await page.waitForTimeout(1000);
  const resources = await page.evaluate(() => performance.getEntriesByType('resource').map((entry) => entry.name));
  const localWasm = new Set(resources.filter((name) => {
    const url = new URL(name);
    return url.origin === origins[game] && url.pathname.endsWith('.wasm');
  }).map((name) => new URL(name).pathname));
  assert.equal(localWasm.size, 1,
    `${game} must request only its application Wasm locally; saw ${[...localWasm].join(', ')}`);
  const shared = [...new Set(resources.filter((name) => {
    const url = new URL(name);
    return url.origin === assetOrigin && sharedKind(url.pathname);
  }))].sort();
  for (const kind of ['skiko', 'font']) {
    assert.equal(shared.filter((name) => {
      const url = new URL(name);
      return sharedKind(url.pathname) === kind;
    }).length, 1, `${game} must load exactly one shared ${kind} URL`);
  }
  if (expectedSharedUrls) assert.deepEqual(shared, expectedSharedUrls, 'Games must use the same two shared URLs');
  else expectedSharedUrls = shared;
  console.log(`${game} rendered a visible canvas and removed #loading`);
}

async function testPage(origins) {
  const context = await browser.newContext({ viewport: { width: 1280, height: 900 }, serviceWorkers: 'block' });
  context.setDefaultTimeout(timeout);
  const page = await context.newPage();
  page.on('pageerror', (error) => fail(`JavaScript exception: ${error.stack || error.message}`));
  page.on('console', (message) => { if (message.type() === 'error') fail(`Console error: ${message.text()}`); });
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (['data:', 'blob:', 'about:'].includes(url.protocol)) return;
    if (!Object.values(origins).includes(url.origin)) fail(`Unexpected external request: ${request.method()} ${url.href}`);
  });
  page.on('requestfailed', (request) => fail(`Resource request failed: ${request.url()} (${request.failure()?.errorText})`));
  page.on('response', (response) => {
    if (response.status() >= 400) fail(`Resource returned HTTP ${response.status()}: ${response.url()}`);
    if (response.fromServiceWorker()) fail(`Resource unexpectedly came from a service worker: ${response.url()}`);
  });
  return { context, page };
}

async function checkOrder(order, origins) {
  phase = order.join(' → ');
  const start = requests.length;
  const { context, page } = await testPage(origins);
  try {
    for (const game of order) {
      phase = `${order.join(' → ')} / ${game}`;
      await loadGame(page, game, origins);
      await Promise.all([...serverTasks]);
      assertDownloadedOnce(start, order);
      assert.equal(failures.length, 0, failures.join('\n'));
    }
    console.log(`PASS ${order.join(' → ')}: one shared Skiko download and one shared font download`);
  } finally {
    await context.close();
  }
}

async function checkPortal(game, origins) {
  const order = ['portal', game];
  phase = order.join(' → ');
  const start = requests.length;
  const { context, page } = await testPage(origins);
  try {
    const viewport = game === 'nana' ? { width: 390, height: 844 } : { width: 1280, height: 900 };
    await page.setViewportSize(viewport);
    console.log(`Loading portal before ${game} with a cold browser cache`);
    await page.goto(origins.portal + '/', { waitUntil: 'domcontentloaded', timeout });
    await page.waitForFunction((urls) => {
      const loaded = performance.getEntriesByType('resource').map((entry) => entry.name);
      return urls.every((url) => loaded.includes(url));
    }, expectedSharedUrls, { timeout });
    await page.waitForLoadState('networkidle', { timeout: Math.min(timeout, 30000) });
    await Promise.all([...serverTasks]);
    assertDownloadedOnce(start, order);
    assert.deepEqual(sharedRequests(start).map((request) => request.url).sort(), expectedSharedUrls,
      'Portal must preload the exact two URLs used by the games');
    const early = requests.slice(start);
    assert.deepEqual(early.filter((request) => ['dream', 'nana'].includes(request.kind)), [],
      'Portal must not request either game before a card is selected');
    assert.deepEqual(early.filter((request) => /\.(wasm|ttf|otf|woff2?)$/i.test(request.pathname))
      .map((request) => request.url).sort(), expectedSharedUrls,
      'Portal must preload only the shared renderer and Chinese font');
    assert.equal(failures.length, 0, failures.join('\n'));

    phase = `${order.join(' → ')} / game`;
    await Promise.all([
      page.waitForURL(origins[game] + '/', { timeout }),
      page.locator(`a.game[href="${origins[game]}/"]`).click(),
    ]);
    await waitForGame(page, game, origins);
    await Promise.all([...serverTasks]);
    assertDownloadedOnce(start, order);
    assert.equal(failures.length, 0, failures.join('\n'));

    phase = `${order.join(' → ')} / return to portal (${viewport.width}px)`;
    // Playwright CSS locators traverse open shadow roots used by Compose WebElementView.
    // A document.querySelector() lookup would miss links inside those roots.
    const portalReturn = page.locator('a.portal-return');
    await portalReturn.waitFor({ state: 'visible', timeout });
    assert.equal(await portalReturn.count(), 1, `${game} must render one return-to-portal link`);
    assert.equal((await portalReturn.innerText()).trim(), '返回门户');
    assert.equal(await portalReturn.evaluate(node => node.href), origins.portal + '/',
      `${game} return link must point to the local test portal`);
    const bounds = await portalReturn.boundingBox();
    assert.ok(bounds && bounds.width > 0 && bounds.height > 0 && bounds.x >= 0 && bounds.y >= 0 &&
      bounds.x + bounds.width <= viewport.width && bounds.y + bounds.height <= viewport.height,
    `${game} return link must fit inside the ${viewport.width}px viewport`);
    const pageCount = context.pages().length;
    await Promise.all([
      page.waitForURL(origins.portal + '/', { waitUntil: 'domcontentloaded', timeout }),
      portalReturn.click(),
    ]);
    assert.equal(context.pages().length, pageCount, 'Returning to the portal must use the same tab');
    for (const target of ['dream', 'nana']) {
      await page.locator(`a.game[href="${origins[target]}/"]`).waitFor({ state: 'visible', timeout });
    }
    await page.waitForLoadState('networkidle', { timeout: Math.min(timeout, 30000) });
    await Promise.all([...serverTasks]);
    assertDownloadedOnce(start, [...order, 'portal']);
    assert.equal(failures.length, 0, failures.join('\n'));
    console.log(`PASS portal → ${game} → portal at ${viewport.width}px: return link works in the same tab and shared resources stayed cached`);
  } finally {
    await context.close();
  }
}

async function cleanup() {
  await browser?.close().catch(() => {});
  browser = undefined;
  if (server) {
    const current = server;
    server = undefined;
    await new Promise((resolve) => {
      current.close(resolve);
      current.closeAllConnections?.();
    });
  }
}

async function main() {
  await checkOutputs();
  const { chromium } = require('playwright');
  const origins = await startServer();
  const launchOptions = {
    headless: process.env.SMOKE_HEADFUL !== '1',
    args: [
      '--host-resolver-rules=MAP *.samedream.test 127.0.0.1, MAP * ~NOTFOUND, EXCLUDE localhost',
      '--no-proxy-server',
      '--disable-background-networking',
      '--disable-component-update',
      '--disable-domain-reliability',
      '--disable-sync',
      '--no-first-run',
      '--use-angle=swiftshader',
      '--enable-unsafe-swiftshader',
    ],
    timeout,
  };
  if (process.env.SMOKE_CHROME_PATH) launchOptions.executablePath = process.env.SMOKE_CHROME_PATH;
  else launchOptions.channel = 'chrome';
  browser = await chromium.launch(launchOptions);
  await checkOrder(['dream', 'nana'], origins);
  await checkOrder(['nana', 'dream'], origins);
  await checkPortal('dream', origins);
  await checkPortal('nana', origins);
  assert.equal(failures.length, 0, failures.join('\n'));
  console.log('PASS direct game switches and both portal entries; no duplicate shared downloads, private game preloads, resource failures, or JavaScript errors');
}

const watchdog = setTimeout(() => {
  console.error('FAIL smoke test exceeded its overall timeout');
  process.exitCode = 1;
  setTimeout(() => process.exit(1), 5000).unref();
  cleanup().finally(() => process.exit(1));
}, Number.isFinite(timeout) ? 8 * timeout + 60000 : 60000);
watchdog.unref();

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.once(signal, () => {
    console.error(`Stopping smoke test after ${signal}`);
    setTimeout(() => process.exit(signal === 'SIGINT' ? 130 : 143), 5000).unref();
    cleanup().finally(() => process.exit(signal === 'SIGINT' ? 130 : 143));
  });
}

main().catch((error) => {
  console.error(`FAIL ${error.stack || error.message}`);
  if (failures.length) console.error(failures.join('\n'));
  process.exitCode = 1;
}).finally(async () => {
  clearTimeout(watchdog);
  await cleanup();
});
