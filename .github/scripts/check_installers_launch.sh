#!/usr/bin/env bash
#
# Installs every desktop installer found in a directory (.dmg, .pkg, .deb, .msi), starts the
# installed GTFS Validator app, and fails if it does not stay up.
#
# The GUI never exits on its own, so the check is:
#   - the app exits within LAUNCH_WAIT_SECONDS -> fail (crashed at startup)
#   - the app is still running, but logged an uncaught exception -> fail
#     (SEVERE logs alone are not checked: the update check logs one when offline)
#   - otherwise -> pass, and the app is stopped
#
# Usage: check_installers_launch.sh <installers directory>

set -euo pipefail

INSTALLERS_DIR="${1:?usage: $0 <installers directory>}"
APP_NAME="GTFS Validator"
LAUNCH_WAIT_SECONDS="${LAUNCH_WAIT_SECONDS:-30}"
WORK_DIR="$(mktemp -d)"
checked=0

check_launch() {
  local label="$1"
  shift
  local output="${WORK_DIR}/launch-output.txt"
  echo "::group::Launch ${label}"

  "$@" >"${output}" 2>&1 &
  local pid=$!
  local elapsed=0
  while ((elapsed < LAUNCH_WAIT_SECONDS)); do
    if ! kill -0 "${pid}" 2>/dev/null; then
      local status=0
      wait "${pid}" || status=$?
      cat "${output}"
      echo "::endgroup::"
      echo "::error::${label}: the app exited after ${elapsed}s with status ${status}, it should keep running"
      return 1
    fi
    sleep 1
    elapsed=$((elapsed + 1))
  done

  kill "${pid}" 2>/dev/null || true
  if [[ "${RUNNER_OS:-}" == "Windows" ]]; then
    taskkill //F //IM "${APP_NAME}.exe" >/dev/null 2>&1 || true
  fi
  wait "${pid}" 2>/dev/null || true
  cat "${output}"
  echo "::endgroup::"

  if grep -Eq "Exception in thread|Uncaught application exception|Failed to launch JVM" "${output}"; then
    echo "::error::${label}: the app is running but logged an uncaught exception during startup"
    return 1
  fi
  echo "${label}: the app started and kept running for ${LAUNCH_WAIT_SECONDS}s"
}

check_dmg() {
  local dmg="$1"
  local mount_point="${WORK_DIR}/dmg"
  mkdir -p "${mount_point}"
  hdiutil attach -nobrowse -readonly -mountpoint "${mount_point}" "${dmg}" >/dev/null
  local result=0
  check_launch "$(basename "${dmg}")" \
    "${mount_point}/${APP_NAME}.app/Contents/MacOS/${APP_NAME}" || result=$?
  hdiutil detach "${mount_point}" >/dev/null || true
  return "${result}"
}

check_pkg() {
  local pkg="$1"
  sudo installer -pkg "${pkg}" -target /
  check_launch "$(basename "${pkg}")" "/Applications/${APP_NAME}.app/Contents/MacOS/${APP_NAME}"
}

check_deb() {
  local deb="$1"
  local package
  package="$(dpkg-deb -f "${deb}" Package)"
  sudo apt-get install -y "$(realpath "${deb}")" xvfb
  local executable
  # The bundled runtime ships a second "bin/${APP_NAME}" under lib/runtime.
  executable="$(dpkg -L "${package}" | grep "/bin/${APP_NAME}$" | grep -v "/lib/runtime/" | head -n 1)"
  if [[ -z "${executable}" ]]; then
    echo "::error::$(basename "${deb}"): ${APP_NAME} launcher not found after install"
    return 1
  fi
  # Linux runners have no display, so the GUI runs in a virtual one.
  check_launch "$(basename "${deb}")" xvfb-run -a "${executable}"
}

check_msi() {
  local msi="$1"
  local log="${WORK_DIR}/msi-install.log"
  powershell -NoProfile -Command "
    \$p = Start-Process msiexec.exe -Wait -PassThru -ArgumentList '/i', '\"$(cygpath -w "${msi}")\"', '/qn', '/l*v', '\"$(cygpath -w "${log}")\"'
    exit \$p.ExitCode" || {
    cat "${log}"
    echo "::error::$(basename "${msi}"): msiexec install failed"
    return 1
  }
  local executable
  executable="$(find "$(cygpath -u "${LOCALAPPDATA}")" "$(cygpath -u "${PROGRAMFILES}")" \
    -maxdepth 3 -name "${APP_NAME}.exe" -print -quit 2>/dev/null)"
  if [[ -z "${executable}" ]]; then
    echo "::error::$(basename "${msi}"): ${APP_NAME}.exe not found after install"
    return 1
  fi
  check_launch "$(basename "${msi}")" "${executable}"
}

failed=0
shopt -s nullglob
for installer in "${INSTALLERS_DIR}"/*.dmg "${INSTALLERS_DIR}"/*.pkg \
  "${INSTALLERS_DIR}"/*.deb "${INSTALLERS_DIR}"/*.msi; do
  checked=$((checked + 1))
  case "${installer}" in
    *.dmg) check_dmg "${installer}" || failed=1 ;;
    *.pkg) check_pkg "${installer}" || failed=1 ;;
    *.deb) check_deb "${installer}" || failed=1 ;;
    *.msi) check_msi "${installer}" || failed=1 ;;
  esac
done

if ((checked == 0)); then
  echo "::error::No installers found in ${INSTALLERS_DIR}"
  exit 1
fi
exit "${failed}"
