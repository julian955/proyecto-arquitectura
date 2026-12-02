const { MongoClient } = require('mongodb');
const { createAuth } = require('./auth.cjs');
const { createApp } = require('./app.cjs');
const telemetry = require('./telemetry.cjs');

const client = new MongoClient(process.env.MONGODB_URI || 'mongodb://localhost:27017/uch_auth');
async function main() {
  const auth = createAuth(client.db().collection('users'), process.env.JWT_SECRET || 'change-me-this-secret-must-be-at-least-32-bytes-long');
  await client.connect();
  await auth.seed();
  const port = Number(process.env.PORT || 8081);
  const server = createApp(auth, client.db()).listen(port, '0.0.0.0', () => console.log('auth-service listening on port ' + port));
  for (const signal of ['SIGINT', 'SIGTERM']) process.once(signal, () => {
    server.close(async () => { await client.close(); await telemetry.shutdown(); process.exit(0); });
  });
}
main().catch(async error => { console.error(error); await client.close(); await telemetry.shutdown(); process.exit(1); });
