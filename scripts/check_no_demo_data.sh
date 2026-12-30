#!/usr/bin/env bash
set -euo pipefail

TARGET_DIR="app/src/main"

if [ ! -d "${TARGET_DIR}" ]; then
  echo "ERROR: ${TARGET_DIR} directory not found." >&2
  exit 1
fi

DEMO_PATTERNS=(
  "MockRepository"
  "Layla Mansour"
  "layla\\.mansour@example\\.com"
  "SIM-PREVIEW"
  "Visual prototype"
  "local sample data"
  "sample balances only"
  "prototype preview"
  "Offline preview"
  "Prototype request saved"
  "Prototype only"
  "Make another preview"
  "Submit Demo Completion"
  "Preview failed state"
  "Send Message \\(Preview\\)"
  "Simulated request"
  "Simulated payout failure"
  "PrototypeBanner"
  "AdminSimulatedNotice"
  "simulate_failure_button"
)

FAILED=0
for pattern in "${DEMO_PATTERNS[@]}"; do
  if grep -rnIE -- "${pattern}" "${TARGET_DIR}"; then
    echo "ERROR: Forbidden demo/prototype token matched pattern: ${pattern}" >&2
    FAILED=1
  fi
done

# Check for secret/service_role keys excluding the explicit key-rejection validator in SupabaseConfig.kt
for pattern in "sb_secret_" "service_role"; do
  if grep -rnIE --exclude="SupabaseConfig.kt" -- "${pattern}" "${TARGET_DIR}"; then
    echo "ERROR: Forbidden secret key marker matched pattern: ${pattern}" >&2
    FAILED=1
  fi
done

if [ "${FAILED}" -ne 0 ]; then
  echo "FAIL: Production source set (${TARGET_DIR}) contains forbidden demo or secret markers." >&2
  exit 1
fi

echo "PASS: Zero forbidden demo or secret markers found in ${TARGET_DIR}."
