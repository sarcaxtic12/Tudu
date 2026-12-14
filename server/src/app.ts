import crypto from 'node:crypto';
import express, { type Express, type NextFunction, type Request, type Response } from 'express';
import rateLimit from 'express-rate-limit';
import helmet from 'helmet';
import type { ServerConfig } from './config.js';
import { APP_VERSION } from './version.js';

const HMAC_KEY = crypto.randomBytes(32);

function constantTimeTokenEquals(expected: string, provided: string): boolean {
  if (expected.length === 0 || provided.length === 0) {
    return false;
  }
  const expectedDigest = crypto.createHmac('sha256', HMAC_KEY).update(expected).digest();
  const providedDigest = crypto.createHmac('sha256', HMAC_KEY).update(provided).digest();
  return crypto.timingSafeEqual(expectedDigest, providedDigest);
}

function extractBearerToken(headerValue: string | undefined): string {
  if (!headerValue) {
    return '';
  }
  const match = /^Bearer\s+(\S+)$/i.exec(headerValue.trim());
  return match?.[1] ?? '';
}

export function createApp(config: ServerConfig): Express {
  const app = express();

  app.disable('x-powered-by');
  app.set('trust proxy', 1);

  app.use(
    helmet({
      contentSecurityPolicy: {
        useDefaults: true,
      },
      hsts: {
        maxAge: 31536000,
        includeSubDomains: true,
      },
    }),
  );

  app.use(express.json({ limit: '1mb' }));

  // Minimal public liveness endpoint (only unauthenticated /api/* route).
  app.get('/api/health', (_req: Request, res: Response) => {
    res.status(200).json({ ok: true, version: APP_VERSION });
  });

  // Strict rate limiter targeting repeated failed authentication attempts.
  const failedAuthLimiter = rateLimit({
    windowMs: config.authRateLimitWindowMs,
    limit: config.authRateLimitMaxFailures,
    standardHeaders: 'draft-7',
    legacyHeaders: false,
    skipSuccessfulRequests: true,
    message: { error: 'Too many authentication failures. Please try again later.' },
  });

  const requireBearerToken = (req: Request, res: Response, next: NextFunction): void => {
    const provided = extractBearerToken(req.header('authorization'));
    if (!constantTimeTokenEquals(config.apiToken, provided)) {
      res.status(401).json({ error: 'Unauthorized' });
      return;
    }
    next();
  };

  // Fail closed on every /api/* route other than /api/health.
  app.use('/api', failedAuthLimiter, requireBearerToken);

  app.use('/api', (_req: Request, res: Response) => {
    res.status(404).json({ error: 'Not found' });
  });

  return app;
}
