#!/usr/bin/env bash
# Asks every question in config/gold-questions.yml through the real tutor (Bedrock), scores the answers, prints
# a report and writes it to reports/. Logged against the seeded "Gold Runner (seeded)" student ($5.00 cap).
# Needs Postgres, ingested chunks and the Bedrock settings. Usage (from backend/):
#   scripts/gold-run.sh [--file gold|heldout|<path.yml>] [ids]
#   --file: question set (default gold); heldout is the held-out pool, not for tuning
#   ids:    optional comma-separated question ids, e.g. scripts/gold-run.sh 18 (default: all questions)
set -euo pipefail
cd "$(dirname "$0")/.."
FILE=gold
if [ "${1:-}" = "--file" ]; then
  FILE="${2:?--file needs gold, heldout or a .yml path}"
  shift 2
fi
./mvnw -q spring-boot:run \
  "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --praxis.gold=true --praxis.gold.file=${FILE} --praxis.gold-ids=${1:-}"
