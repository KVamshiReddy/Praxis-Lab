#!/usr/bin/env bash
# Asks every question in config/gold-questions.yml through the real tutor (Bedrock), scores the answers, prints
# a report and writes it to reports/. Logged against the seeded "Gold Runner (seeded)" student ($5.00 cap).
# Needs Postgres, ingested chunks and the Bedrock settings. Usage (from backend/): scripts/gold-run.sh [ids]
#   ids: optional comma-separated question ids, e.g. scripts/gold-run.sh 18 (default: all questions)
set -euo pipefail
cd "$(dirname "$0")/.."
./mvnw -q spring-boot:run \
  "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --praxis.gold=true --praxis.gold-ids=${1:-}"
