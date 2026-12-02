const { NodeSDK } = require('@opentelemetry/sdk-node');
const { HttpInstrumentation } = require('@opentelemetry/instrumentation-http');
const { ExpressInstrumentation } = require('@opentelemetry/instrumentation-express');
const { MongoDBInstrumentation } = require('@opentelemetry/instrumentation-mongodb');

const sdk = new NodeSDK({
  serviceName: 'auth-service',
  instrumentations: [new HttpInstrumentation(), new ExpressInstrumentation(), new MongoDBInstrumentation()],
});
sdk.start();
module.exports = sdk;
