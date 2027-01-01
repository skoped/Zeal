#!/usr/bin/env bash
# Fetch the two prebuilt Waydroid libraries the rootless prep copies from the
# app's native library dir into the guest (libwaydroid_libhidlbase.so and
# libwaydroid_task_service.so). They are not built by this repo; the pinned
# upstream anYemu GPU libs release carries them. Each file is SHA-256 checked.
#
# Usage: scripts/rootless/fetch-waydroid-libs.sh [--out DIR]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
OUT_DIR="${REPO_ROOT}/app/src/main/jniLibs/arm64-v8a"
TAR_URL="https://github.com/lwar780/anYemu/releases/download/gpu-libs-30e9a2c6dceb-ndk28.2/gpu-libs-arm64-v8a.tar.gz"
LIBHIDLBASE_SHA256="e2b627e1523252de42b9546ce0d26083971d41e3a9d42df2d6746751c32e5590"
TASK_SERVICE_SHA256="a7edb7543ff21cd381ef9dc197165f29faacd93a29341f141d1c6f5ef50efe9b"

while [ $# -gt 0 ]; do
  case "$1" in
    --out)
      [ $# -ge 2 ] || { echo "ERROR: --out requires a path" >&2; exit 2; }
      OUT_DIR="$2"
      shift 2
      ;;
    -h|--help)
      sed -n '2,8p' "${BASH_SOURCE[0]}" | sed 's/^# \?//'
      exit 0
      ;;
    *)
      echo "ERROR: unknown argument: $1" >&2
      exit 2
      ;;
  esac
done

mkdir -p "${OUT_DIR}"

verify() {
  local file="$1" want="$2"
  [ -f "${file}" ] && [ "$(sha256sum "${file}" | awk '{print $1}')" = "${want}" ]
}

if verify "${OUT_DIR}/libwaydroid_libhidlbase.so" "${LIBHIDLBASE_SHA256}" &&
   verify "${OUT_DIR}/libwaydroid_task_service.so" "${TASK_SERVICE_SHA256}"; then
  echo "Waydroid prebuilt libs already present and verified."
  exit 0
fi

TMP="$(mktemp -d)"
trap 'rm -rf "${TMP}"' EXIT
curl -fsSL -o "${TMP}/gpu-libs.tar.gz" "${TAR_URL}"
tar -xzf "${TMP}/gpu-libs.tar.gz" -C "${TMP}" \
  libwaydroid_libhidlbase.so libwaydroid_task_service.so

verify "${TMP}/libwaydroid_libhidlbase.so" "${LIBHIDLBASE_SHA256}" || {
  echo "ERROR: libwaydroid_libhidlbase.so checksum mismatch" >&2; exit 1; }
verify "${TMP}/libwaydroid_task_service.so" "${TASK_SERVICE_SHA256}" || {
  echo "ERROR: libwaydroid_task_service.so checksum mismatch" >&2; exit 1; }

cp -f "${TMP}/libwaydroid_libhidlbase.so" "${TMP}/libwaydroid_task_service.so" "${OUT_DIR}/"
chmod 0644 "${OUT_DIR}/libwaydroid_libhidlbase.so" "${OUT_DIR}/libwaydroid_task_service.so"
echo "Fetched and verified Waydroid prebuilt libs into ${OUT_DIR}"
