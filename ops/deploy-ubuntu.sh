#!/usr/bin/env bash
set -euo pipefail

# Atomic deployment script for Tudu on labserver.
# Coexists with Pi-hole (53/80/443), Meridian V2 (4100 / Funnel :8443), and SSH (4422).

export PATH="/home/hyder/.local/node/bin:${PATH}"

APP_DIR="${TUDU_APP_DIR:-/home/hyder/tudu}"
SERVER_DIR="${APP_DIR}/server"
DATA_DIR="${APP_DIR}/data"
BACKUP_DIR="${APP_DIR}/backups"
RELEASES_DIR="${TUDU_RELEASES_DIR:-${SERVER_DIR}/data/releases}"
DB_PATH="${TUDU_DB_PATH:-${DATA_DIR}/tudu.db}"
HEALTH_URL="http://127.0.0.1:4200/api/health"

mkdir -p "${DATA_DIR}" "${BACKUP_DIR}" "${RELEASES_DIR}"

# 1. Atomic hot SQLite backup via VACUUM INTO (retain last 7)
if [[ -f "${DB_PATH}" ]]; then
  STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
  BACKUP_FILE="${BACKUP_DIR}/tudu-${STAMP}.db"
  echo "[deploy] Creating hot SQLite backup: ${BACKUP_FILE}"
  node -e "
    const { DatabaseSync } = require('node:sqlite');
    const db = new DatabaseSync(process.argv[1]);
    db.exec('PRAGMA busy_timeout = 5000;');
    db.exec(\"VACUUM INTO '\" + process.argv[2].replace(/'/g, \"''\") + \"'\");
    db.close();
  " "${DB_PATH}" "${BACKUP_FILE}"

  # Retain only the 7 most recent backups
  ls -1t "${BACKUP_DIR}"/tudu-*.db 2>/dev/null | tail -n +8 | xargs -r -d '\n' rm -f
else
  echo "[deploy] No SQLite DB at ${DB_PATH} yet; skipping hot backup."
fi

# 2. Install dependencies & compile TypeScript ESM server
echo "[deploy] Installing server dependencies and building..."
cd "${SERVER_DIR}"
npm ci
npm run build

EXPECTED_VERSION="$(node -e "
  const fs = require('node:fs');
  const src = fs.readFileSync('src/version.ts', 'utf8');
  const m = /APP_VERSION\s*=\s*'([^']+)'/.exec(src);
  if (!m) process.exit(1);
  console.log(m[1]);
")"

# 3. Restart systemd service
echo "[deploy] Restarting tudu.service..."
sudo systemctl restart tudu.service

# 4. Assert /api/health returns ok=true and matches expected version
echo "[deploy] Verifying ${HEALTH_URL} (expected version ${EXPECTED_VERSION})..."
for attempt in $(seq 1 15); do
  if BODY="$(curl -fsS --max-time 3 "${HEALTH_URL}" 2>/dev/null)"; then
    ACTUAL_VERSION="$(node -e "
      const data = JSON.parse(process.argv[1]);
      if (data.ok !== true) process.exit(1);
      console.log(data.version || '');
    " "${BODY}" || true)"
    if [[ "${ACTUAL_VERSION}" == "${EXPECTED_VERSION}" ]]; then
      echo "[deploy] Health check PASSED: ${BODY}"
      exit 0
    fi
  fi
  sleep 1
done

echo "[deploy] ERROR: Health check failed or version mismatch (expected ${EXPECTED_VERSION})." >&2
sudo systemctl status tudu.service --no-pager || true
exit 1
