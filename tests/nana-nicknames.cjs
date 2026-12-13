#!/usr/bin/env node
'use strict';
const assert = require('node:assert/strict');
const net = require('node:net');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { chromium } = require('playwright');
const root = path.resolve(__dirname, '..');
function pause(ms) {
  return new Promise(resolve => setTimeout(resolve, ms).unref());
}
let preview, browser, stopping = false, blocked = 0;

async function freePorts() {
  for (let attempt = 0; attempt < 20; attempt++) {
    const port = 20000 + Math.floor(Math.random() * 30000), probes = [];
    try {
      for (let offset = 0; offset < 3; offset++) {
        const probe = net.createServer(); probes.push(probe);
        await new Promise((resolve, reject) => probe.once('error', reject).listen(port + offset, '127.0.0.1', resolve));
      }
      return port;
    } catch {} finally { await Promise.all(probes.map(probe => new Promise(resolve => probe.close(resolve)))); }
  }
  throw new Error('Could not reserve three local preview ports');
}
async function stop() {
  if (stopping) return;
  stopping = true;
  await browser?.close().catch(() => {});
  if (preview && preview.exitCode === null && preview.signalCode === null) {
    const exited = once(preview, 'exit'); preview.kill('SIGTERM');
    await Promise.race([exited, pause(5000)]);
    if (preview.exitCode === null && preview.signalCode === null) { try { process.kill(process.platform === 'win32' ? preview.pid : -preview.pid, 'SIGKILL'); } catch {} }
  }
}
async function ready(page, url) {
  await page.goto(url, { waitUntil: 'domcontentloaded' });
  await page.locator('input[data-nana-nickname]').first().waitFor();
  await page.locator('#loading').waitFor({ state: 'detached' });
  await page.waitForLoadState('networkidle');
}
async function shown(page, name) {
  const text = page.locator('[data-nana-player-text]').filter({ hasText: name }).first();
  await text.waitFor();
  assert.ok((await text.textContent()).includes(name), 'Nickname must remain literal Unicode text');
  assert.equal(await text.locator('b').count(), 0, 'Nickname markup must not become HTML');
}
async function main() {
  const port = await freePorts(), base = `http://127.0.0.1:${port + 2}`;
  preview = spawn(process.execPath, ['tools/preview.cjs'], { cwd: root, detached: process.platform !== 'win32', env: { ...process.env, PORT: String(port) }, stdio: ['ignore', 'pipe', 'pipe'] });
  preview.stderr.resume();
  await new Promise((resolve, reject) => {
    const timer = setTimeout(() => reject(new Error('Local preview did not start; build and bundle first')), 60000);
    preview.stdout.on('data', data => { if (data.toString().includes('本地桌游室')) { clearTimeout(timer); resolve(); } });
    preview.once('error', () => { clearTimeout(timer); reject(new Error('Could not start local preview')); });
    preview.once('exit', () => { clearTimeout(timer); reject(new Error('Local preview exited')); });
  });
  browser = await chromium.launch({ ...(process.env.SMOKE_CHROME_PATH ? { executablePath: process.env.SMOKE_CHROME_PATH } : { channel: 'chrome' }),
    args: ['--disable-background-networking', '--no-proxy-server', '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const pages = [];
  for (let session = 0; session < 2; session++) {
    const context = await browser.newContext({ viewport: { width: 1360, height: 1100 }, serviceWorkers: 'block' });
    context.setDefaultTimeout(20000);
    await context.route('**/*', route => { const url = new URL(route.request().url());
      return url.hostname === '127.0.0.1' && [port, port + 1, port + 2].includes(Number(url.port)) ? route.continue() : (blocked++, route.abort()); });
    await context.routeWebSocket('**', socket => { const url = new URL(socket.url());
      if (url.hostname === '127.0.0.1' && Number(url.port) === port + 2) socket.connectToServer(); else { blocked++; socket.close(); } });
    pages.push(await context.newPage());
  }
  const [host, guest] = pages, hostName = '𠮷🙂<b>龘</b>猫猫', guestName = '𰻞齉🦄';
  assert.equal(hostName.length, 14);
  await ready(host, base);
  const input = host.locator('input[data-nana-nickname]').first();
  assert.equal(await input.evaluate(node => node.maxLength), 14);
  await input.click();
  const ime = await host.context().newCDPSession(host);
  await ime.send('Input.imeSetComposition', { text: 'xi', selectionStart: 2, selectionEnd: 2 });
  await ime.send('Input.insertText', { text: '曦' });
  assert.equal(await input.inputValue(), '曦');
  await host.mouse.click(930, 397);
  await input.waitFor({ state: 'hidden' });
  await host.keyboard.press('Escape');
  await input.waitFor();
  assert.equal(await input.inputValue(), '曦');
  await input.fill('');
  await input.pressSequentially(hostName + 'EXTRA');
  assert.equal(await input.inputValue(), hostName, 'Limit must count UTF-16 units');
  const [created] = await Promise.all([host.waitForResponse(response => response.request().method() === 'POST' && new URL(response.url()).pathname === '/api/rooms'), host.mouse.click(415, 675)]);
  assert.ok(created.ok(), 'Room creation failed');
  const { roomCode } = await created.json(); assert.match(roomCode, /^[A-Z0-9]{6}$/);
  await shown(host, hostName);
  await ready(guest, `${base}/#/join/${roomCode}`);
  await guest.locator('input[data-nana-nickname]').first().fill(guestName);
  await guest.mouse.click(1020, 490);
  for (const page of pages) { await shown(page, hostName); await shown(page, guestName); }
  for (const [page, name] of [[host, hostName], [guest, guestName]]) {
    assert.equal(await page.evaluate(() => localStorage.getItem('nana_nickname_v1')), name);
    await ready(page, base); assert.equal(await page.locator('input[data-nana-nickname]').first().inputValue(), name);
  }
  await guest.setViewportSize({ width: 390, height: 844 });
  await guest.waitForFunction(() => document.body.shadowRoot?.querySelector('canvas')?.getBoundingClientRect().width === 390);
  const mobile = guest.locator('input[data-nana-nickname]').first(), mobileName = '𰻞🙂'.repeat(5);
  await mobile.click();
  await mobile.fill('');
  await guest.keyboard.insertText(mobileName);
  assert.equal(await mobile.inputValue(), mobileName.slice(0, 14));
  assert.ok(await mobile.evaluate(node => { const box = node.getBoundingClientRect(); return node.matches(':focus') && box.width > 0 && box.left >= 0 && box.right <= innerWidth; }));
  assert.equal(blocked, 0, 'A request outside the local preview was blocked');
  console.log('PASS Nana Unicode nicknames, literal markup, two-player seating, persistence, UTF-16 limit and mobile input');
}
const watchdog = setTimeout(() => { setTimeout(() => process.exit(1), 10000).unref(); stop().finally(() => process.exit(1)); }, 240000);
for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => { stop().finally(() => process.exit(1)); });
main().catch(error => { console.error(String(error.message).replace(/([?&]token=)[^\s&]+/gi, '$1[redacted]')); process.exitCode = 1; })
  .finally(async () => { clearTimeout(watchdog); await stop(); });
