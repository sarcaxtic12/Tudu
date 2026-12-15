import { createApp } from './app.js';
import { loadConfig } from './config.js';
import { GoogleGenAICategorizerClient } from './domain/categorizer.js';
import { TuduDatabase } from './storage/db.js';
import { APP_VERSION } from './version.js';

const config = loadConfig(process.env);

if (config.nodeEnv === 'production' && config.apiToken.length < 32) {
  console.error('FATAL: TUDU_API_TOKEN must be set (>= 32 chars) in production.');
  process.exit(1);
}

const database = new TuduDatabase(config.dbPath);
const geminiClient =
  config.geminiApiKey.length > 0 ? new GoogleGenAICategorizerClient(config.geminiApiKey) : undefined;

const app = createApp(config, { database, geminiClient });

const server = app.listen(config.port, config.host, () => {
  console.log(`Tudu server v${APP_VERSION} listening on http://${config.host}:${config.port}`);
});

const shutdown = (signal: string): void => {
  console.log(`Received ${signal}, shutting down Tudu server...`);
  server.close(() => {
    database.close();
    process.exit(0);
  });
};

process.on('SIGINT', () => shutdown('SIGINT'));
process.on('SIGTERM', () => shutdown('SIGTERM'));
