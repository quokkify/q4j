#!/bin/bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
script="${script_dir}/run_selenium_grid.sh"

grep -Fq 'repo_root="$(pwd)" || exit 1' "$script"
grep -Fq 'export SELENIUM_GRID_MOUNT="${repo_root}/tools/environment/assets/selenium-grid/generated"' "$script"
grep -Fq 'chmod 0644 "$tmp_config"' "$script"
grep -Fq 'trap '\''rm -f "$tmp_config"'\'' EXIT' "$script"

tmp_root="$(mktemp -d)"
tmp_bin="${tmp_root}/bin"
tmp_tmp="${tmp_root}/tmp"
cleanup() {
  rm -rf "$tmp_root"
}
trap cleanup EXIT INT TERM
install -d -m 0755 "$tmp_bin" "$tmp_tmp"

# Run the production script in a minimal isolated repository tree. The mocks only
# satisfy Docker/Grid readiness; config rendering and filesystem operations are real.
install -d -m 0755 \
  "${tmp_root}/tools/environment/scripts/infra/modules/selenium" \
  "${tmp_root}/tools/environment/scripts/infra" \
  "${tmp_root}/tools/environment/assets/selenium-grid"
cp "$script" "${tmp_root}/tools/environment/scripts/infra/modules/selenium/run_selenium_grid.sh"
cp "${script_dir}/../../compose_utils.sh" "${tmp_root}/tools/environment/scripts/infra/compose_utils.sh"
cp "${script_dir}/../../../../assets/selenium-grid/config.toml" \
  "${tmp_root}/tools/environment/assets/selenium-grid/config.toml"

cat > "${tmp_bin}/docker" <<MOCK
#!/bin/bash
echo "\$*" >> "${tmp_root}/docker-calls"
MOCK
cat >> "${tmp_bin}/docker" <<'MOCK'
if [[ "${1:-}" == compose ]]; then
  for arg in "$@"; do
    if [[ "$arg" == port ]]; then
      printf '%s\n' '0.0.0.0:4444'
      exit 0
    fi
  done
fi
exit 0
MOCK
cat > "${tmp_bin}/curl" <<'MOCK'
#!/bin/bash
printf '%s\n' '{"value":{"ready":true}}'
MOCK
chmod 0755 "${tmp_bin}/docker" "${tmp_bin}/curl"

run_env=(PATH="${tmp_bin}:$PATH" TMPDIR="$tmp_tmp" COMPOSE_PROJECT_NAME=isolated-grid)
(
  cd "$tmp_root"
  env -u CI -u GRID_WEBKITGTK_ENABLE "${run_env[@]}" ./tools/environment/scripts/infra/modules/selenium/run_selenium_grid.sh
)

generated="${tmp_root}/tools/environment/assets/selenium-grid/generated/config.toml"
[[ -f "$generated" ]]
[[ "$(< "$generated")" == *'isolated-grid_default'* ]]
[[ "$(< "${tmp_root}/docker-calls")" != *webkitgtk* ]]
cmp "$generated" <(sed 's/__NETWORK__/isolated-grid_default/g' "${tmp_root}/tools/environment/assets/selenium-grid/config.toml")
[[ "$(stat -c '%a' "$generated")" == 644 ]]
[[ "$(stat -c '%a' "${generated%/*}")" == 755 ]]
[[ "$(< "${tmp_root}/tools/environment/.selenium-grid.env")" == 'BROWSER_REMOTE_URL=http://localhost:4444/wd/hub' ]]

# WebKitGTK is opt-in: the flag adds a second browser image and waits for its slots, not just for a ready hub.
cat > "${tmp_bin}/curl" <<MOCK
#!/bin/bash
echo poll >> "${tmp_root}/polls"
browser=chrome
[[ "\$(wc -l < "${tmp_root}/polls")" -gt 1 ]] && browser=safari
printf '{"value":{"ready":true,"nodes":[{"slots":[{"stereotype":{"browserName": "%s"}}]}]}}\n' "\$browser"
MOCK
(
  cd "$tmp_root"
  env -u CI GRID_WEBKITGTK_ENABLE=true "${run_env[@]}" \
    ./tools/environment/scripts/infra/modules/selenium/run_selenium_grid.sh
)
[[ "$(wc -l < "${tmp_root}/polls")" -eq 2 ]]
webkitgtk_configs="$(grep '^configs = ' "$generated")"
webkitgtk_image="$(grep -oE 'ghcr\.io/quokkify/selenium-webkitgtk@sha256:[a-f0-9]{64}' "$script")"
[[ "$webkitgtk_configs" == *'selenium/standalone-chromium:'*"\"${webkitgtk_image}\", "'"{\"browserName\":\"safari\",\"se:downloadsEnabled\":true,'*'isolated-grid_default\"}}"]' ]]
grep -Fxq "pull --quiet ${webkitgtk_image}" "${tmp_root}/docker-calls"

expect_failure() {
  local message="$1" output
  shift
  if output="$(cd "$tmp_root" && env -u CI "$@" "${run_env[@]}" \
    ./tools/environment/scripts/infra/modules/selenium/run_selenium_grid.sh 2>&1)"; then
    echo "expected a failure: ${message}" >&2
    return 1
  fi
  [[ "$output" == *"$message"* ]]
}
expect_failure 'GRID_WEBKITGTK_ENABLE must be true or false, got: 1' GRID_WEBKITGTK_ENABLE=1
config_template="${tmp_root}/tools/environment/assets/selenium-grid/config.toml"
cp "$config_template" "${tmp_root}/config.backup"
printf 'configs = [\n]\n' > "$config_template"
expect_failure 'no one-line configs array' GRID_WEBKITGTK_ENABLE=true
cp "${tmp_root}/config.backup" "$config_template"

# Force render_config to fail and prove the production trap removes its temp file.
fail_bin="${tmp_root}/fail-bin"
install -d -m 0755 "$fail_bin"
cat > "${fail_bin}/sed" <<'MOCK'
#!/bin/bash
exit 1
MOCK
chmod 0755 "${fail_bin}/sed"
if (
  cd "$tmp_root"
  env -u CI PATH="$fail_bin:${tmp_bin}:$PATH" TMPDIR="$tmp_tmp" \
    ./tools/environment/scripts/infra/modules/selenium/run_selenium_grid.sh
); then
  echo 'render failure unexpectedly succeeded' >&2
  exit 1
fi
shopt -s nullglob
leftovers=("${tmp_tmp}"/*)
[[ "${#leftovers[@]}" -eq 0 ]]
printf '%s\n' 'production Selenium Grid script checks passed'
