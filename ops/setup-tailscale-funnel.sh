#!/usr/bin/env bash
set -euo pipefail

# Exposes Tudu (127.0.0.1:4200) worldwide via Tailscale Funnel strictly on port 10000.
# Refuses to run unless TUDU_API_TOKEN is configured (>= 32 chars, non-placeholder).

ENV_FILE="${TUDU_ENV_FILE:-/home/hyder/tudu/server/.env}"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "ERROR: ${ENV_FILE} not found. Configure TUDU_API_TOKEN before enabling Funnel." >&2
  exit 1
fi

TOKEN_LINE="$(grep -E '^TUDU_API_TOKEN=' "${ENV_FILE}" | tail -n 1 | tr -d '\r' || true)"
TOKEN_VALUE="${TOKEN_LINE#TUDU_API_TOKEN=}"
# Trim surrounding whitespace and single/double quotes
TOKEN_VALUE="$(printf '%s' "${TOKEN_VALUE}" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' -e "s/^['\"]//" -e "s/['\"]$//")"

if [[ -z "${TOKEN_VALUE}" || "${TOKEN_VALUE}" == *replace-with-* || "${#TOKEN_VALUE}" -lt 32 ]]; then
  echo "ERROR: Refusing to enable Tailscale Funnel without a valid >=32-char TUDU_API_TOKEN in ${ENV_FILE}." >&2
  exit 1
fi

echo "[funnel] Enabling Tailscale Funnel on HTTPS port 10000 -> http://127.0.0.1:4200"
echo "[funnel] (Port 443 remains Pi-hole; Port 8443 remains Meridian V2.)"
sudo tailscale funnel --bg --https=10000 http://127.0.0.1:4200
sudo tailscale funnel status
