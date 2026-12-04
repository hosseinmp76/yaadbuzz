#!/usr/bin/env bash
# Build the Yaadbuzz image (JVM or native) and push it to Docker Hub.
#
# Usage (from repo root):
#   export DOCKERHUB_USER=youruser   # optional: defaults to hosseinmp762
#   export IMAGE_TAG=1.0.0-SNAPSHOT  # optional
#   ./development/push-dockerhub.sh
#
# Build a native image instead of JVM (uses a GraalVM builder container,
# so no local GraalVM install is required):
#   NATIVE=1 ./development/push-dockerhub.sh
#   # or:
#   ./development/push-dockerhub.sh --native
#
# Optional: SKIP_BUILD=1 to push an image that already exists locally.
set -euo pipefail

NATIVE="${NATIVE:-0}"
for arg in "$@"; do
  case "$arg" in
    --native)
      NATIVE=1
      ;;
    *)
      echo "Unknown argument: $arg" >&2
      exit 1
      ;;
  esac
done

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

echo "${ROOT}"

DOCKERHUB_USER="${DOCKERHUB_USER:-hosseinmp762}"
IMAGE_NAME="${IMAGE_NAME:-yaadbuzz}"
IMAGE_TAG="${IMAGE_TAG:-1.0.0-SNAPSHOT}"
# Quinoa passes this to Vite, which embeds the image tag in the site footer.
export VITE_APP_VERSION="${IMAGE_TAG}"
LOCAL_IMAGE="${DOCKERHUB_USER}/${IMAGE_NAME}:${IMAGE_TAG}"

if [[ "${SKIP_BUILD:-0}" != "1" ]]; then
  goals=(package)
  native_args=()
  if [[ "${NATIVE}" == "1" ]]; then
    # Start fresh when switching between JVM and native packaging.
    goals=(clean package)
    native_args=(-Dnative -Dquarkus.native.container-build=true)
  fi

  echo "==> Building ${LOCAL_IMAGE}"
  ./mvnw "${goals[@]}" -DskipTests "${native_args[@]}" \
    -Dquarkus.container-image.build=true \
    -Dquarkus.container-image.group="${DOCKERHUB_USER}" \
    -Dquarkus.container-image.name="${IMAGE_NAME}" \
    -Dquarkus.container-image.tag="${IMAGE_TAG}"
fi

if ! docker image inspect "${LOCAL_IMAGE}" >/dev/null 2>&1; then
  echo "Local image not found: ${LOCAL_IMAGE}" >&2
  echo "Build first or unset SKIP_BUILD." >&2
  exit 1
fi

echo "==> Logging in to Docker Hub (skip if already logged in)"
docker login


echo "==> Pushing"
docker push "${LOCAL_IMAGE}"

echo "Done."
echo "  ${LOCAL_IMAGE}"
