#!/usr/bin/env bash
# Manual check: ask one real question through Bedrock and print the answer, citations and cost.
# Needs Postgres running, ingested chunks, and BEDROCK_REGION, BEDROCK_TUTOR_MODEL_ID, AWS_PROFILE set
# (in the environment or the repo-root .env). Logged against the seeded demo student and its cost cap.
# Usage (from backend/): scripts/tutor-check.sh "What are Apple's main risk factors?"
set -euo pipefail
cd "$(dirname "$0")/.."
if [ $# -gt 0 ]; then
  export PRAXIS_TUTOR_CHECKQUESTION="$1"
fi
./mvnw -q spring-boot:run \
  "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --praxis.tutor.check=true"
