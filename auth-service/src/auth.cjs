const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const { ObjectId } = require('mongodb');

class HttpError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

// Count-based sliding window: 4 calls, minimum 2, 50% failures, 10s open, one probe.
class CircuitBreaker {
  constructor({ now = Date.now, timeout = 1000 } = {}) {
    this.now = now; this.timeout = timeout; this.results = [];
    this.state = 'CLOSED'; this.openedAt = 0; this.probing = false;
  }
  async run(action, preserveHttpErrors = true) {
    const unavailable = () => new HttpError(503, 'AUTH_DEPENDENCY_UNAVAILABLE');
    if (this.state === 'OPEN') {
      if (this.now() - this.openedAt < 10000) throw unavailable();
      this.state = 'HALF_OPEN';
    }
    const probe = this.state === 'HALF_OPEN';
    if (probe && this.probing) throw unavailable();
    if (probe) this.probing = true;
    let timer;
    try {
      const value = await Promise.race([
        Promise.resolve().then(action),
        new Promise((_, reject) => { timer = setTimeout(() => reject(unavailable()), this.timeout); }),
      ]);
      this.record(false, probe);
      return value;
    } catch (error) {
      this.record(true, probe);
      if (preserveHttpErrors && error instanceof HttpError) throw error;
      throw unavailable();
    } finally { clearTimeout(timer); if (probe) this.probing = false; }
  }
  record(failed, probe) {
    if (probe) {
      this.state = failed ? 'OPEN' : 'CLOSED'; this.results = [];
      if (failed) this.openedAt = this.now();
      return;
    }
    if (this.state !== 'CLOSED') return;
    this.results.push(failed); this.results = this.results.slice(-4);
    if (this.results.length >= 2 && this.results.filter(Boolean).length / this.results.length >= 0.5) {
      this.state = 'OPEN'; this.openedAt = this.now();
    }
  }
}

function createAuth(users, secret, breaker = new CircuitBreaker(), { adminEmail = 'admin@uch.local', adminPassword = 'admin123' } = {}) {
  const key = Buffer.from(secret, 'utf8');
  if (key.length < 32) throw new Error('JWT_SECRET must contain at least 32 bytes');
  const algorithm = key.length >= 64 ? 'HS512' : key.length >= 48 ? 'HS384' : 'HS256';
  return {
    async seed() {
      if (!await users.findOne({ email: adminEmail })) {
        await users.insertOne({ email: adminEmail, passwordHash: await bcrypt.hash(adminPassword, 10), role: 'ADMIN', status: 'ACTIVE' });
      }
    },
    register(email, password) {
      return breaker.run(async () => {
        if (await users.findOne({ email })) throw new HttpError(409, 'EMAIL_EXISTENTE');
        const user = { email, passwordHash: await bcrypt.hash(password, 10), role: 'CLIENT', status: 'INACTIVE' };
        const { insertedId } = await users.insertOne(user);
        return { id: insertedId.toString(), email, status: user.status };
      }, false);
    },
    login(email, password) {
      return breaker.run(async () => {
        const user = await users.findOne({ email });
        if (!user || user.status !== 'ACTIVE' || !await bcrypt.compare(password, user.passwordHash)) throw new HttpError(401, 'CREDENCIALES_INVALIDAS');
        return { token: jwt.sign({ role: user.role, email: user.email }, key, { subject: user._id.toString(), expiresIn: 600, algorithm }) };
      });
    },
    changeStatus(id, status, authorization) {
      if (!authorization?.startsWith('Bearer ')) throw new HttpError(401);
      let claims;
      try { claims = jwt.verify(authorization.slice(7), key, { algorithms: ['HS256', 'HS384', 'HS512'] }); }
      catch { throw new HttpError(401); }
      if (claims.role !== 'ADMIN') throw new HttpError(403);
      return breaker.run(async () => {
        const _id = /^[a-f\d]{24}$/i.test(id) ? new ObjectId(id) : id;
        const user = await users.findOne({ _id });
        if (!user) throw new HttpError(404);
        await users.updateOne({ _id }, { $set: { status } });
        return { id: user._id.toString(), status };
      });
    },
  };
}
module.exports = { createAuth, CircuitBreaker, HttpError };
