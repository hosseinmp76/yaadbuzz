#!/usr/bin/env bash
# Run Quarkus tests against disposable services without loading the project's .env.
set -euo pipefail

project_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
test_dir="$(mktemp -d "${TMPDIR:-/tmp}/yaadbuzz-tests.XXXXXXXX")"
trap 'rm -rf -- "$test_dir"' EXIT

# Copy the working files, including uncommitted changes. Quinoa is disabled in tests.
tar -C "$project_dir" --exclude='src/main/webui/node_modules' --exclude='src/main/webui/dist' \
  -cf - pom.xml mvnw .mvn src | tar -C "$test_dir" -xf -

cd "$test_dir"
./mvnw -Dquarkus.compose.devservices.enabled=false test "$@"
