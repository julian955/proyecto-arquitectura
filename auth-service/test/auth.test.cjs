const { test } = require('node:test');
const assert = require('node:assert/strict');
const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { ObjectId } = require('mongodb');
const { createAuth, CircuitBreaker } = require('../src/auth.cjs');
const { createApp } = require('../src/app.cjs');
const secret = 'change-me-this-secret-must-be-at-least-32-bytes-long';

function fixture() {
  const records = [];
  const users = {
    async findOne(query) { return records.find(u => Object.entries(query).every(([k, v]) => String(u[k]) === String(v))) || null; },
    async insertOne(user) { user._id = new ObjectId(); records.push(user); return { insertedId: user._id }; },
    async updateOne(query, update) { Object.assign(await this.findOne(query), update.$set); },
  };
  return { records, users, auth: createAuth(users, secret) };
}

test('seed is idempotent and preserves existing Spring BCrypt hashes and IDs', async () => {
  const { auth, records } = fixture();
  await auth.seed(); await auth.seed();
  assert.equal(records.length, 1);
  records[0].passwordHash = records[0].passwordHash.replace('$2b$', '$2a$');
  const { token } = await auth.login('admin@uch.local', 'admin123');
  const claims = jwt.verify(token, Buffer.from(secret));
  assert.equal(claims.sub, records[0]._id.toString());
  assert.equal(claims.role, 'ADMIN');
  assert.equal(claims.exp - claims.iat, 600);
  assert.equal(jwt.decode(token, { complete: true }).header.alg, 'HS384');
});

test('registration, inactive login, admin activation and client authorization', async () => {
  const { auth, users, records } = fixture();
  await auth.seed();
  const admin = (await auth.login('admin@uch.local', 'admin123')).token;
  const registered = await auth.register('client@test.local', 'password');
  assert.equal(registered.status, 'INACTIVE');
  assert.equal(records[1].role, 'CLIENT');
  assert.ok(await bcrypt.compare('password', records[1].passwordHash));
  // Isolated breaker avoids sharing the previous scenario's failure window.
  const inactive = createAuth(users, secret);
  await assert.rejects(inactive.login('client@test.local', 'password'), { status: 401 });
  assert.deepEqual(await auth.changeStatus(registered.id, 'ACTIVE', `Bearer ${admin}`), { id: registered.id, status: 'ACTIVE' });
  const client = (await auth.login('client@test.local', 'password')).token;
  assert.throws(() => auth.changeStatus(registered.id, 'INACTIVE', `Bearer ${client}`), { status: 403 });
  assert.throws(() => auth.changeStatus(registered.id, 'INACTIVE'), { status: 401 });
  assert.throws(() => auth.changeStatus(registered.id, 'INACTIVE', 'Bearer invalid'), { status: 401 });
  await assert.rejects(createAuth(users, secret).changeStatus(new ObjectId().toString(), 'ACTIVE', `Bearer ${admin}`), { status: 404 });
  await assert.rejects(createAuth(users, secret).register('client@test.local', 'password'), { status: 503 });
});

test('cloud bootstrap uses configured credentials and never overwrites an existing admin', async () => {
  const { users, records } = fixture();
  const configured = createAuth(users, secret, undefined, { adminEmail: 'owner@example.com', adminPassword: 'strong-demo-password-123' });
  await configured.seed();
  assert.equal(records.length, 1);
  assert.equal(records[0].email, 'owner@example.com');
  assert.equal(records[0].role, 'ADMIN');
  assert.equal(jwt.verify((await configured.login('owner@example.com', 'strong-demo-password-123')).token, Buffer.from(secret)).role, 'ADMIN');
  const originalHash = records[0].passwordHash;
  await createAuth(users, secret, undefined, { adminEmail: 'owner@example.com', adminPassword: 'different-password-123' }).seed();
  assert.equal(records.length, 1); assert.equal(records[0].passwordHash, originalHash);
});

test('breaker opens after two failures, rejects calls and recovers with one probe', async () => {
  let time = 0;
  const breaker = new CircuitBreaker({ now: () => time });
  const fail = () => { throw new Error('Mongo unavailable'); };
  await assert.rejects(breaker.run(fail), { status: 503 });
  await assert.rejects(breaker.run(fail), { status: 503 });
  assert.equal(breaker.state, 'OPEN');
  await assert.rejects(breaker.run(() => assert.fail('must not execute')), { status: 503 });
  time = 10000;
  let release;
  const probe = breaker.run(() => new Promise(resolve => { release = resolve; }));
  await Promise.resolve();
  await assert.rejects(breaker.run(() => 1), { status: 503 });
  release('recovered');
  assert.equal(await probe, 'recovered');
  assert.equal(breaker.state, 'CLOSED');
});

test('breaker enforces operation timeout', async () => {
  const breaker = new CircuitBreaker({ timeout: 10 });
  await assert.rejects(breaker.run(() => new Promise(() => {})), { status: 503 });
});

test('HTTP routes retain JSON contracts and health status', async t => {
  const { auth } = fixture();
  await auth.seed();
  const server = createApp(auth, { async command() {} }).listen(0, '127.0.0.1');
  await new Promise(resolve => server.once('listening', resolve));
  t.after(() => new Promise(resolve => server.close(resolve)));
  const base = `http://127.0.0.1:${server.address().port}`;
  const response = await fetch(`${base}/sesiones`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: 'admin@uch.local', password: 'admin123' }) });
  assert.equal(response.status, 200);
  assert.equal(typeof (await response.json()).token, 'string');
  assert.deepEqual(await (await fetch(`${base}/actuator/health`)).json(), { status: 'UP' });
  assert.equal((await fetch(`${base}/sesiones`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' })).status, 400);
});
