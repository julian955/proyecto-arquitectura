const express = require('express');
const { trace } = require('@opentelemetry/api');
const { HttpError } = require('./auth.cjs');

function createApp(auth, db) {
  const app = express();
  app.disable('x-powered-by');
  app.use((req, res, next) => {
    const span = trace.getActiveSpan();
    if (span) res.set('X-Trace-Id', span.spanContext().traceId);
    next();
  });
  app.use(express.json());
  const credentials = (req, res, next) => {
    if (typeof req.body?.email !== 'string' || typeof req.body?.password !== 'string') return next(new HttpError(400, 'SOLICITUD_INVALIDA'));
    next();
  };
  app.post('/usuarios', credentials, async (req, res) => res.json(await auth.register(req.body.email, req.body.password)));
  app.post('/sesiones', credentials, async (req, res) => res.json(await auth.login(req.body.email, req.body.password)));
  app.patch('/usuarios/:id/estado', async (req, res) => {
    if (typeof req.body?.status !== 'string') throw new HttpError(400, 'SOLICITUD_INVALIDA');
    res.json(await auth.changeStatus(req.params.id, req.body.status, req.get('authorization')));
  });
  app.get('/actuator/health', async (req, res) => {
    try { await db.command({ ping: 1 }); res.json({ status: 'UP' }); }
    catch { res.status(503).json({ status: 'DOWN' }); }
  });
  app.get('/actuator/info', (req, res) => res.json({}));
  app.use((req, res, next) => next(new HttpError(404)));
  app.use((error, req, res, next) => {
    const status = error.status || 500;
    if (status >= 500) console.error('auth-service:', error.message);
    res.status(status).json({ timestamp: new Date().toISOString(), status, error: require('node:http').STATUS_CODES[status], path: req.path });
  });
  return app;
}
module.exports = { createApp };
