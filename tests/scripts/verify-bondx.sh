#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
JAR_PATH="${REPO_ROOT}/target/bondx.jar"
OUT_DIR="${REPO_ROOT}/output/verify-sh"

mkdir -p "${OUT_DIR}"
trap 'rm -rf "${OUT_DIR}"' EXIT

if [[ ! -f "${JAR_PATH}" ]]; then
  echo "Building BondX JAR..."
  (cd "${REPO_ROOT}" && ./mvnw -B package -DskipTests)
fi

java -jar "${JAR_PATH}" --help >/dev/null
java -jar "${JAR_PATH}" --input "${REPO_ROOT}/samples/portfolio.json" --output "${OUT_DIR}/sample-seq.json"
java -jar "${JAR_PATH}" --input "${REPO_ROOT}/samples/portfolio.json" --output "${OUT_DIR}/sample-par.json" --parallel true
java -jar "${JAR_PATH}" --input "${REPO_ROOT}/tests/fixtures/evaluation-verify.json" --output "${OUT_DIR}/eval.json"

set +e
java -jar "${JAR_PATH}" --input "${OUT_DIR}/nonexistent.json" --output "${OUT_DIR}/fail.json" 2>/dev/null
MISSING_CODE=$?
set -e
if [[ "${MISSING_CODE}" -eq 0 ]]; then
  echo "Expected non-zero exit code for missing input file" >&2
  exit 1
fi

echo "Shell verification passed."
