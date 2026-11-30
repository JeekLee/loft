// Disposable proof probe. Never print a cookie, token, header, URL, or response body.
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';
const require = createRequire(new URL('../../apps/web/package.json', import.meta.url));
const WebSocket = require('ws');
const [stage, directory] = process.argv.slice(2);
const base = process.env.PROOF_URL;
assert.match(base ?? '', /^http:\/\/127\.0\.0\.1:\d+$/u);
const jar = new Map();
const file = (name) => `${directory}/${name}.json`;
const save = (name) => writeFile(file(name), JSON.stringify([...jar]), { mode: 0o600 });
async function load(name) {
  jar.clear();
  for (const [key, value] of JSON.parse(await readFile(file(name), 'utf8'))) jar.set(key, value);
}
async function call(path, status, method = 'GET', body) {
  const headers = { Host: 'localhost', Origin: 'http://localhost', Cookie: [...jar].map(([k, v]) => `${k}=${v}`).join('; ') };
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = decodeURIComponent(jar.get('XSRF-TOKEN') ?? '');
  if (body) headers['Content-Type'] = 'application/json';
  const response = await fetch(`${base}${path}`, { method, headers, body: body ? JSON.stringify(body) : undefined, redirect: 'manual', signal: AbortSignal.timeout(10000) });
  assert.equal(response.status, status, 'Unexpected status');
  for (const cookie of response.headers.getSetCookie()) {
    const [pair] = cookie.split(';'); const index = pair.indexOf('=');
    const key = pair.slice(0, index); const value = pair.slice(index + 1);
    if (/max-age=0(?:;|$)/iu.test(cookie) || value === '') jar.delete(key);
    else jar.set(key, value);
    if (/^LOFT_(ACCESS|TEMP|REFRESH)=/u.test(cookie) && value !== '') {
      assert.match(cookie, /;\s*HttpOnly(?:;|$)/iu);
      assert.match(cookie, /;\s*SameSite=Lax(?:;|$)/iu);
      assert.match(cookie, /;\s*Path=\/(?:;|$)/iu);
      assert.doesNotMatch(cookie, /;\s*Domain=/iu);
      assert.doesNotMatch(cookie, /;\s*Secure(?:;|$)/iu); // HTTP e2e contract
      const maxAge = /;\s*Max-Age=(\d+)(?:;|$)/iu.exec(cookie);
      assert.ok(maxAge);
      assert.ok(Number(maxAge[1]) > 0 && Number(maxAge[1]) <= (key === 'LOFT_REFRESH' ? 2592000 : 900));
    }
  }
  if ((stage === 'jwt-flow' || stage === 'forward') && (path.startsWith('/api/auth/') || path === '/api/logout')) {
    assert.equal(response.headers.get('Cache-Control'), 'no-store');
  }
  return response;
}
async function login(email, name, avatar) {
  jar.clear(); await call('/api/me', 401);
  await call('/api/dev/login', 204, 'POST', { email, name, avatar });
  await call('/api/me', 200);
}
async function ws() {
  await new Promise((resolve, reject) => {
    const socket = new WebSocket(`${base.replace('http:', 'ws:')}/ws`, {
      origin: 'http://localhost', handshakeTimeout: 5000,
      headers: { Host: 'localhost', Cookie: [...jar].map(([k, v]) => `${k}=${v}`).join('; ') },
    });
    socket.once('open', () => { socket.close(); resolve(); });
    socket.once('error', () => { socket.terminate(); reject(new Error('WebSocket proof failed')); });
  });
}
try {
  await call('/', 200);
  await call('/actuator/health', 200);
  if (stage === 'old-seed') {
    await login('seed@proof.loft.test', 'ProofSeed', true); assert.ok(jar.has('LOFT_SESSION'));
    await ws(); await save('old-session');
    await login('onboard@proof.loft.test');
    const viewer = await (await call('/api/me', 200)).json(); assert.equal(viewer.onboarding, 'NICKNAME');
  } else if (stage === 'jwt-flow') {
    await load('old-session'); await call('/api/me', 401);
    assert.ok(!jar.has('LOFT_SESSION'));
    await login('jwt@proof.loft.test', 'ProofJwt', false);
    assert.ok(jar.has('LOFT_TEMP')); assert.ok(!jar.has('LOFT_REFRESH'));
    const manifest = await (await call('/assets/art/avatar/avatar-manifest.json', 200)).json();
    await call('/api/me/avatar', 200, 'PUT', manifest.default);
    assert.ok(jar.has('LOFT_ACCESS') && jar.has('LOFT_REFRESH')); assert.ok(!jar.has('LOFT_TEMP'));
    const viewerResponse = await call('/api/me', 200); assert.equal(viewerResponse.headers.get('X-Loft-Token-Kind'), 'ACCESS');
    await call('/api/auth/csrf', 204);
    const beforeRefresh = jar.get('LOFT_REFRESH');
    await call('/api/auth/refresh', 204, 'POST'); await ws();
    assert.notEqual(jar.get('LOFT_REFRESH'), beforeRefresh);
    await call('/api/logout', 204, 'POST'); assert.ok(!jar.has('LOFT_ACCESS') && !jar.has('LOFT_REFRESH'));
    await call('/api/me', 401);
    // Preserve a LIVE family/access pair, not the already-revoked logout sample.
    await login('jwt@proof.loft.test'); await save('stale-jwt');
  } else if (stage === 'rollback-login') {
    await load('old-session'); await call('/api/me', 401);
    await load('stale-jwt'); await call('/api/me', 401);
    await login('seed@proof.loft.test'); await ws(); await save('rollback-session');
    await login('onboard@proof.loft.test');
    assert.equal((await (await call('/api/me', 200)).json()).onboarding, 'NICKNAME');
  } else if (stage === 'rollback-restart') {
    await load('rollback-session'); await call('/api/me', 200); await ws();
  } else if (stage === 'forward') {
    await load('rollback-session'); await call('/api/me', 401);
    await load('stale-jwt'); await call('/api/me', 401);
    await call('/api/auth/csrf', 204); await call('/api/auth/refresh', 401, 'POST');
    await login('seed@proof.loft.test'); await call('/api/me', 200); await ws();
  } else throw new Error('Unknown proof stage');
  console.log(`${stage}=PASS`);
} catch {
  console.error(`${stage}=FAIL (details suppressed to protect authentication material)`);
  process.exitCode = 1;
}
