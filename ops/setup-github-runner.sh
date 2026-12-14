#!/usr/bin/env bash
set -euo pipefail

# Installs a dedicated repo-scoped GitHub Actions self-hosted runner for Tudu on labserver.
# Isolated at /home/hyder/actions-runner-tudu so it never collides with Meridian's /home/hyder/actions-runner.
#
# Usage:
#   RUNNER_TOKEN="<registration-token-from-github-repo-settings>" ./ops/setup-github-runner.sh

RUNNER_DIR="/home/hyder/actions-runner-tudu"
RUNNER_NAME="labserver-tudu"
RUNNER_LABELS="self-hosted,Linux,X64,tudu-laptop"
REPO_URL="https://github.com/sarcaxtic12/Tudu"
RUNNER_VERSION="${RUNNER_VERSION:-2.323.0}"

if [[ -z "${RUNNER_TOKEN:-}" ]]; then
  echo "ERROR: Set RUNNER_TOKEN from GitHub -> Settings -> Actions -> Runners -> New self-hosted runner." >&2
  exit 1
fi

mkdir -p "${RUNNER_DIR}"
cd "${RUNNER_DIR}"

if [[ ! -f "./config.sh" ]]; then
  if [[ -z "${RUNNER_SHA256:-}" ]]; then
    echo "ERROR: Set RUNNER_SHA256 to the official SHA-256 checksum from GitHub Actions runner releases before downloading." >&2
    exit 1
  fi
  TARBALL="actions-runner-linux-x64-${RUNNER_VERSION}.tar.gz"
  curl -fsSL -o "${TARBALL}" "https://github.com/actions/runner/releases/download/v${RUNNER_VERSION}/${TARBALL}"
  echo "${RUNNER_SHA256}  ${TARBALL}" | sha256sum -c -
  tar xzf "${TARBALL}"
  rm -f "${TARBALL}"
fi

./config.sh \
  --url "${REPO_URL}" \
  --token "${RUNNER_TOKEN}" \
  --name "${RUNNER_NAME}" \
  --labels "${RUNNER_LABELS}" \
  --work "_work" \
  --unattended \
  --replace

sudo ./svc.sh install hyder
sudo ./svc.sh start
sudo ./svc.sh status
