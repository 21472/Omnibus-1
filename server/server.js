#!/usr/bin/env node
/**
 * Omnibus sync server — a drop-in replacement for the artifact-hosting
 * sandbox's window.storage, so the web app (and the Android app built
 * from it) can sync across real, separate devices instead of just one
 * browser tab or one phone's local storage.
 *
 * Deliberately tiny: no framework, no dependencies, one file. It knows
 * nothing about buses, drivers, or students — it's a generic key/value
 * store behind a few HTTP verbs, because that's all webapp/omnibus.html
 * ever asked window.storage for. All the actual bus-tracker logic (event
 * log, state, recipients) stays exactly where it was, client-side.
 *
 * Run:   node server.js
 * Env:   PORT            (default 8787)
 *        OMNIBUS_TOKEN    shared secret; if set, every request must send
 *                        Authorization: Bearer <token>. Unset = no auth
 *                        (fine for a quick local test, not for anything
 *                        reachable from the internet — this app carries
 *                        real students' names and bus-boarding times).
 *        DATA_FILE       where state is persisted (default ./data.json)
 */
const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = parseInt(process.env.PORT || '8787', 10);
const TOKEN = process.env.OMNIBUS_TOKEN || '';
const DATA_FILE = process.env.DATA_FILE || path.join(__dirname, 'data.json');

let store = {};
try {
  store = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
} catch (e) {
  store = {}; // first run, or file doesn't exist yet
}

let saveTimer = null;
function persist() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => {
    fs.writeFile(DATA_FILE, JSON.stringify(store), (err) => {
      if (err) console.error('failed to persist data.json:', err.message);
    });
  }, 200); // debounce bursts of writes (e.g. several polls landing at once)
}

function isAuthorized(req) {
  if (!TOKEN) return true;
  const header = req.headers['authorization'] || '';
  return header === `Bearer ${TOKEN}`;
}

function setCors(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, PUT, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Authorization, Content-Type');
}

const server = http.createServer((req, res) => {
  setCors(res);

  if (req.method === 'OPTIONS') {
    res.writeHead(204);
    return res.end();
  }

  const url = new URL(req.url, `http://${req.headers.host}`);

  if (url.pathname === '/health') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    return res.end(JSON.stringify({ ok: true, keys: Object.keys(store).length }));
  }

  const match = url.pathname.match(/^\/api\/storage\/([^/]+)$/);
  if (!match) {
    res.writeHead(404);
    return res.end('not found');
  }
  const key = decodeURIComponent(match[1]);

  if (!isAuthorized(req)) {
    res.writeHead(401, { 'Content-Type': 'text/plain' });
    return res.end('unauthorized');
  }

  if (req.method === 'GET') {
    const value = Object.prototype.hasOwnProperty.call(store, key) ? store[key] : null;
    res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end(value === null ? '' : value);
  }

  if (req.method === 'PUT') {
    let body = '';
    req.on('data', (chunk) => {
      body += chunk;
      if (body.length > 10 * 1024 * 1024) req.destroy(); // 10MB guard
    });
    req.on('end', () => {
      store[key] = body;
      persist();
      res.writeHead(204);
      res.end();
    });
    return;
  }

  res.writeHead(405);
  res.end('method not allowed');
});

server.listen(PORT, () => {
  console.log(`Omnibus sync server listening on :${PORT}`);
  console.log(TOKEN ? 'Auth: enabled (Bearer token required)' : 'Auth: DISABLED — set OMNIBUS_TOKEN before exposing this beyond localhost');
  console.log(`Data file: ${DATA_FILE}`);
});
