const { MongoClient } = require('mongodb');
const { createAuth } = require('./auth.cjs');
const { createApp } = require('./app.cjs');
const telemetry = require('./telemetry.cjs');

const client = new MongoClient(process.env.MONGODB_URI || 'mongodb://localhost:27017/uch_auth');
async function main() {
  const secret = process.env.JWT_SECRET || 'change-me-this-secret-must-be-at-least-32-bytes-long';
  const adminEmail = process.env.ADMIN_EMAIL || 'admin@uch.local';
  const adminPassword = process.env.ADMIN_PASSWORD || 'admin123';
  if (process.env.NODE_ENV === 'production' && (
    secret === 'change-me-this-secret-must-be-at-least-32-bytes-long' || !process.env.ADMIN_EMAIL ||
    !process.env.ADMIN_PASSWORD || adminPassword.length < 12 || adminPassword === 'admin123'
  )) throw new Error('Production requires JWT_SECRET and ADMIN_EMAIL/ADMIN_PASSWORD (at least 12 characters)');
  const auth = createAuth(client.db().collection('users'), secret, undefined, { adminEmail, adminPassword });
  await client.connect();
  await auth.seed();
  const port = Number(process.env.PORT || 8081);
  const server = createApp(auth, client.db()).listen(port, '0.0.0.0', () => console.log('auth-service listening on port ' + port));
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => {
    server.close(async () => { await client.close(); await telemetry.shutdown(); process.exit(0); });
  });
}
main().catch(async error => { console.error(error); await client.close(); await telemetry.shutdown(); process.exit(1); });
