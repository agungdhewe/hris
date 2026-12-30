#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

if [[ -f ".env" ]]; then
  while IFS= read -r line || [[ -n "$line" ]]; do
    # Skip empty lines and comments
    [[ -z "$line" || "$line" =~ ^[[:space:]]*# ]] && continue
    # Split on first '='
    key="${line%%=*}"
    val="${line#*=}"
    # Trim whitespace around key
    key="$(echo "$key" | xargs)"
    # Strip surrounding double or single quotes from value if present
    val="${val%\"}"
    val="${val#\"}"
    val="${val%\'}"
    val="${val#\'}"
    export "$key=$val"
  done < ".env"
fi

echo "Starting :hrms:bootRun (profile: dev)..."
exec ./gradlew :hrms:bootRun --args='--spring.profiles.active=dev'
