import { createApp } from './app.js';
import { loadConfig } from './config.js';
import { APP_VERSION } from './version.js';

const config = loadConfig(process.env);

if (config.nodeEnv === 'production' && config.apiToken.length < 32) {
  console.error('FATAL: TUDU_API_TOKEN must be set (>= 32 chars) in production.');
  process.exit(1);
}

const app = createApp(config);

const server = app.listen(config.port, config.host, () => {
  console.log(`Tudu server v${APP_VERSION} listening on http://${config.host}:${config.port}`);
});

const shutdown = (signal: string): void => {
  console.log(`Received ${signal}, shutting down Tudu server...`);
  server.close(() => {
    process.exit(0);
  });
};

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
