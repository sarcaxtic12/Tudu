#!/usr/bin/env bash
set -euo pipefail

# Root-only installer for Tudu's privileged host-control helper daemon.
# Coexists cleanly with Meridian (/run/meridian-host), Pi-hole, and SSH.

if [[ "${EUID}" -ne 0 ]]; then
  echo "[setup-host-helper] ERROR: This script must be run as root (sudo)." >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HELPER_SRC="${SCRIPT_DIR}/tudu-host-helper.mjs"
SERVICE_SRC="${SCRIPT_DIR}/tudu-host-helper.service"
HELPER_DST="/usr/local/libexec/tudu/tudu-host-helper.mjs"
SERVICE_DST="/etc/systemd/system/tudu-host-helper.service"
DROPIN_DIR="/etc/systemd/system/tudu-host-helper.service.d"
DROPIN_FILE="${DROPIN_DIR}/group.conf"
TUDU_SERVICE_USER="${TUDU_SERVICE_USER:-hyder}"
NODE_BIN="/usr/bin/node"

if [[ ! -f "${HELPER_SRC}" || ! -f "${SERVICE_SRC}" ]]; then
  echo "[setup-host-helper] ERROR: Missing source files in ${SCRIPT_DIR}." >&2
  exit 1
fi

# Verify /usr/bin/node resolves to a root-owned, non-group/world-writable system binary.
if [[ ! -x "${NODE_BIN}" ]]; then
  echo "[setup-host-helper] ERROR: ${NODE_BIN} not found or not executable." >&2
  exit 1
fi

RESOLVED_NODE="$(readlink -f "${NODE_BIN}")"
NODE_UID="$(stat -c '%u' "${RESOLVED_NODE}")"
NODE_MODE="$(stat -c '%a' "${RESOLVED_NODE}")"
if [[ "${NODE_UID}" -ne 0 ]]; then
  echo "[setup-host-helper] ERROR: ${RESOLVED_NODE} is not owned by root (uid=${NODE_UID})." >&2
  exit 1
fi
if (( (8#${NODE_MODE} & 8#022) != 0 )); then
  echo "[setup-host-helper] ERROR: ${RESOLVED_NODE} has unsafe group/world write bits (mode=${NODE_MODE})." >&2
  exit 1
fi

# Resolve primary group for the Tudu service user so tudu.service can connect to the Unix socket.
if ! id "${TUDU_SERVICE_USER}" >/dev/null 2>&1; then
  echo "[setup-host-helper] ERROR: Tudu service user '${TUDU_SERVICE_USER}' does not exist." >&2
  exit 1
fi
TUDU_SERVICE_GROUP="$(id -gn "${TUDU_SERVICE_USER}")"

echo "[setup-host-helper] Installing helper to ${HELPER_DST}..."
install -d -m 0755 -o root -g root /usr/local/libexec/tudu
install -m 0755 -o root -g root "${HELPER_SRC}" "${HELPER_DST}"

echo "[setup-host-helper] Installing systemd unit to ${SERVICE_DST}..."
install -m 0644 -o root -g root "${SERVICE_SRC}" "${SERVICE_DST}"

echo "[setup-host-helper] Configuring socket group drop-in (${TUDU_SERVICE_GROUP})..."
install -d -m 0755 -o root -g root "${DROPIN_DIR}"
cat > "${DROPIN_FILE}" <<EOF
[Service]
Environment=TUDU_HOST_HELPER_GROUP=${TUDU_SERVICE_GROUP}
EOF
chmod 0644 "${DROPIN_FILE}"
chown root:root "${DROPIN_FILE}"

echo "[setup-host-helper] Reloading systemd and enabling tudu-host-helper.service..."
systemctl daemon-reload
systemctl enable --now tudu-host-helper.service
systemctl status tudu-host-helper.service --no-pager

echo "[setup-host-helper] Done. Socket expected at /run/tudu-host/control.sock (group=${TUDU_SERVICE_GROUP})."
