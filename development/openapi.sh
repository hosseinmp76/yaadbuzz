#!/usr/bin/env bash
set -euo pipefail

mode="${1:-}"
case "$mode" in
  --write|--check) shift ;;
  *)
    printf 'Usage: %s {--write|--check} [Maven options]\n' "$0" >&2
    exit 2
    ;;
esac

project_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$project_dir"
webui=src/main/webui
codegen="$webui/node_modules/.bin/openapi-typescript"
if [[ ! -x "$codegen" ]]; then
  printf 'Install frontend dependencies with npm --prefix %s ci\n' "$webui" >&2
  exit 1
fi

work_dir="$(mktemp -d "${TMPDIR:-/tmp}/yaadbuzz-openapi.XXXXXXXX")"
trap 'rm -rf -- "$work_dir"' EXIT

# SmallRye exports the schema at build time. An absent UI directory skips the Vite build.
./mvnw "$@" -Dmaven.test.skip=true \
  -Dquarkus.quinoa.ui-dir="$work_dir/no-ui" \
  -Dquarkus.package.output-directory="$work_dir/package" \
  -Dquarkus.smallrye-openapi.store-schema-directory="$work_dir" package
"$codegen" "$work_dir/openapi.yaml" -o "$work_dir/schema.d.ts"

schema="$webui/openapi/openapi.yaml"
types="$webui/src/api/generated/schema.d.ts"
if [[ "$mode" == --write ]]; then
  cp "$work_dir/openapi.yaml" "$schema"
  cp "$work_dir/schema.d.ts" "$types"
  printf 'Updated %s and %s\n' "$schema" "$types"
elif cmp -s "$work_dir/openapi.yaml" "$schema" && cmp -s "$work_dir/schema.d.ts" "$types"; then
  printf 'The OpenAPI snapshot and TypeScript declarations are current.\n'
else
  printf 'Generated API files are stale. Run ./development/openapi.sh --write\n' >&2
  exit 1
fi
