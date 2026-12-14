# Local Server Info (Example Template)

> Copy this file to `LOCAL_SERVER_INFO.md` (which is gitignored) and fill in real values locally.
> **NEVER commit `LOCAL_SERVER_INFO.md`, tokens, or private SSH/Tailscale secrets.**

## Host (`labserver`)
- **SSH:** `ssh -p 4422 hyder@<tailscale-or-lan-host>`
- **Node.js LTS Binary:** `/home/hyder/.local/node/bin/node` (v22.14.0+)
- **App Directory:** `/home/hyder/tudu`
- **SQLite Database Path:** `/home/hyder/tudu/data/tudu.db`
- **Backup Directory:** `/home/hyder/tudu/backups/` (retain last 7 `VACUUM INTO` snapshots)

## Network & Ports
- **Local Bind:** `127.0.0.1:4200`
- **Public HTTPS (Tailscale Funnel):** `https://<your-node>.<your-tailnet>.ts.net:10000`
- **Coexisting Services (DO NOT MODIFY):**
  - Pi-hole: `53`, `80`, `443`
  - Meridian V2: `127.0.0.1:4100` + Tailscale Funnel `:8443`
  - SSH: `4422`

## Environment (`/home/hyder/tudu/server/.env`)
```bash
NODE_ENV=production
HOST=127.0.0.1
PORT=4200
TUDU_API_TOKEN=<64-hex-char-256-bit-random-secret>
TUDU_DB_PATH=/home/hyder/tudu/data/tudu.db
GEMINI_API_KEY=<paid-tier-gemini-api-key>
```

## GitHub Self-Hosted Runner
- **Directory:** `/home/hyder/actions-runner-tudu`
- **Runner Name:** `labserver-tudu`
- **Labels:** `self-hosted,Linux,X64,tudu-laptop`
