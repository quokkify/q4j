#!/bin/bash
set -euo pipefail

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/../../compose_utils.sh"
init_compose_files

CONFIG_PATH="tools/environment/assets/selenium-grid/config.toml"
if [[ -d "$CONFIG_PATH" ]]; then
  echo "[selenium-grid] config path is a directory: $CONFIG_PATH"
  if [[ "${CI:-}" == "true" ]]; then
    rm -rf "$CONFIG_PATH"
  else
    exit 1
  fi
fi

if [[ ! -f "$CONFIG_PATH" ]]; then
  echo "[selenium-grid] missing config file: $CONFIG_PATH"
  exit 1
fi

project_name="${COMPOSE_PROJECT_NAME:-docker}"
selenium_network="${project_name}_default"

webkitgtk_enabled="${GRID_WEBKITGTK_ENABLE:-false}"
if [[ "$webkitgtk_enabled" != "true" && "$webkitgtk_enabled" != "false" ]]; then
  echo "[selenium-grid] GRID_WEBKITGTK_ENABLE must be true or false, got: ${webkitgtk_enabled}" >&2
  exit 1
fi
# Digest only: Selenium Grid reads the tag in "image:tag@digest" as a part of the name and does not find the image.
webkitgtk_image="ghcr.io/quokkify/selenium-webkitgtk@sha256:e1de8ca8313cbb8e9c5037f5a3d0097eb17e401c35c212daa92ebec1430637cd"
# Grid advertises se:downloadsEnabled only for the browsers it knows, and requests that ask for it skip other slots.
webkitgtk_capabilities='"{\"browserName\":\"safari\",\"se:downloadsEnabled\":true,\"hostConfig\":{\"extraHosts\":[\"host.docker.internal:host-gateway\"],\"NetworkMode\":\"__NETWORK__\"}}"'

add_optional_browsers() {
  if [[ "$webkitgtk_enabled" == "true" ]]; then
    GRID_CONFIG_ENTRY="\"${webkitgtk_image}\", ${webkitgtk_capabilities}" \
      awk '/^configs = / && sub(/\][[:space:]]*$/, "") { $0 = $0 ", " ENVIRON["GRID_CONFIG_ENTRY"] "]"; added = 1 }
        { print }
        END { if (!added) { print "[selenium-grid] no one-line configs array in " FILENAME > "/dev/stderr"; exit 1 } }' "$1"
  else
    cat "$1"
  fi
}

render_config() {
  local src="$1"
  local dst="$2"
  add_optional_browsers "$src" | sed -e "s/__NETWORK__/${selenium_network}/g" > "$dst"
}

if [[ "$webkitgtk_enabled" == "true" ]]; then
  echo "[selenium-grid] pulling browser image: ${webkitgtk_image}"
  docker pull --quiet "$webkitgtk_image"
fi

if [[ "${CI:-}" == "true" ]]; then
  SELENIUM_GRID_MOUNT="selenium-grid-config-${project_name}"
  echo "[selenium-grid] preparing volume ${SELENIUM_GRID_MOUNT}"
  docker volume create "${SELENIUM_GRID_MOUNT}" >/dev/null
  tmp_config="$(mktemp)"
  render_config "$CONFIG_PATH" "$tmp_config"
  # renovate: datasource=docker depName=busybox
  cat "$tmp_config" | docker run --rm -i -v "${SELENIUM_GRID_MOUNT}":/opt/selenium/config.d busybox:1.38.0@sha256:850f8d5ddea5167d5818f023fbbf809d9dcffc9d3c844e597e26b27b401ab7d5 \
    sh -c "mkdir -p /opt/selenium/config.d && cat > /opt/selenium/config.d/config.toml"
  rm -f "$tmp_config"
  export SELENIUM_GRID_MOUNT
else
  repo_root="$(pwd)" || exit 1
  export SELENIUM_GRID_MOUNT="${repo_root}/tools/environment/assets/selenium-grid/generated"
  install -d -m 0755 "$SELENIUM_GRID_MOUNT"
  chmod 0755 "$SELENIUM_GRID_MOUNT"
  tmp_config="$(mktemp)"
  trap 'rm -f "$tmp_config"' EXIT
  render_config "$CONFIG_PATH" "$tmp_config"
  chmod 0644 "$tmp_config"
  mv "$tmp_config" "${SELENIUM_GRID_MOUNT}/config.toml"
fi

extract_grid_image_tag() {
  local line
  line="$(grep -E '^[[:space:]]*configs[[:space:]]*=' "$CONFIG_PATH" | head -n1 || true)"
  if [[ -z "$line" ]]; then
    return
  fi
  echo "$line" \
    | sed -E 's/.*\[[[:space:]]*"([^"]+)".*/\1/' \
    | grep -E '.+/.+:.+' || true
}

extract_grid_digest() {
  local line
  line="$(grep -E '^[[:space:]]*# renovate: depName=selenium/standalone-chromium ' "$CONFIG_PATH" | head -n1 || true)"
  if [[ -z "$line" ]]; then
    return
  fi
  echo "$line" \
    | sed -E 's/.*currentDigest=(sha256:[a-f0-9]{64}).*/\1/' \
    | grep -E '^sha256:[a-f0-9]{64}$' || true
}

GRID_IMAGE_TAG="$(extract_grid_image_tag)"
GRID_IMAGE_DIGEST="$(extract_grid_digest)"
if [[ -n "$GRID_IMAGE_TAG" ]]; then
  if [[ -n "$GRID_IMAGE_DIGEST" ]]; then
    GRID_IMAGE="${GRID_IMAGE_TAG%@*}@${GRID_IMAGE_DIGEST}"
    echo "[selenium-grid] pulling grid image: ${GRID_IMAGE}"
    docker pull --quiet "$GRID_IMAGE"
  else
    if [[ ! "$GRID_IMAGE_TAG" =~ @sha256:[a-f0-9]{64}$ ]]; then
      echo "[selenium-grid] browser image must stay digest-pinned: ${GRID_IMAGE_TAG}" >&2
      exit 1
    fi
    echo "[selenium-grid] pulling grid image: ${GRID_IMAGE_TAG}"
    docker pull --quiet "$GRID_IMAGE_TAG"
  fi
fi

echo "[selenium-grid] starting selenium hub + node"
compose_cmd up -d --quiet-pull selenium-hub selenium-node-docker

get_hub_url() {
  local host="${1:-localhost}"
  local port_line
  port_line=$(compose_cmd port selenium-hub 4444 | head -n1 || true)
  if [[ -n "$port_line" ]]; then
    local port="${port_line##*:}"
    echo "http://${host}:${port}/wd/hub"
  else
    echo "http://${host}:4444/wd/hub"
  fi
}

if [[ "${CI:-}" == "true" && "${EXECUTION_MODE:-}" == "DIND" ]]; then
  remote_host="dind"
else
  remote_host="localhost"
fi
REMOTE_HUB_URL="$(get_hub_url "${remote_host}")"
HEALTHCHECK_URL="$(get_hub_url "localhost")"
STATUS_URL="${HEALTHCHECK_URL}/status"
CI_CONTAINER_STATUS_URL="http://localhost:4444/wd/hub/status"

# The hub may still report the node that compose replaced a moment ago, and that node has no WebKitGTK slots.
grid_is_ready() {
  local status
  status="$(tr -d '\n ' <<<"$1")"
  [[ "$status" == *'"ready":true'* ]] || return 1
  [[ "$webkitgtk_enabled" != "true" || "$status" == *'"browserName":"safari"'* ]]
}

wait_interval_in_seconds=1
max_wait_time_in_seconds=60
end_time=$((SECONDS + max_wait_time_in_seconds))
time_left=$max_wait_time_in_seconds

echo "[selenium-grid] waiting for ${STATUS_URL}"
while [ $SECONDS -lt $end_time ]; do
  if [[ "${CI:-}" == "true" ]]; then
    hub_container="$(compose_cmd ps -q selenium-hub | head -n1 || true)"
    if [[ -n "$hub_container" ]]; then
      response="$(docker run --rm --network "container:${hub_container}" curlimages/curl:8.24.0@sha256:7e4453d5b75226300a567e6b7b865d8c0da503d1550bbf5cd57849d69c8d9d4c -sL "$CI_CONTAINER_STATUS_URL" || true)"
    else
      response=""
    fi
  else
    response="$(curl -sL "$STATUS_URL" || true)"
  fi
  if grid_is_ready "$response"; then
    echo "[selenium-grid] ready"
    break
  else
    if [[ -n "$response" ]]; then
      echo "[selenium-grid] not ready yet, ${time_left}s left, status=$(echo "$response" | tr -d '\n' | cut -c1-200)"
    else
      echo "[selenium-grid] not ready yet, ${time_left}s left, status=empty"
    fi
    sleep "$wait_interval_in_seconds"
    time_left=$((time_left - wait_interval_in_seconds))
  fi
done

if [ $SECONDS -ge $end_time ]; then
  echo "[selenium-grid] timeout after ${max_wait_time_in_seconds}s"
  compose_cmd logs --tail=200 selenium-hub selenium-node-docker || true
  exit 1
fi

echo "BROWSER_REMOTE_URL=${REMOTE_HUB_URL}" > tools/environment/.selenium-grid.env

if [[ "${CI:-}" == "true" ]]; then
  node_container="$(compose_cmd ps -q selenium-node-docker | head -n1 || true)"
  if [[ -n "$node_container" ]]; then
    nginx_port_line="$(compose_cmd port nginx 80/tcp 2>/dev/null | head -n1 || true)"
    if [[ -z "$nginx_port_line" ]]; then
      nginx_port_line="$(compose_cmd port nginx 80 2>/dev/null | head -n1 || true)"
    fi
    echo "[selenium-grid] nginx port line: ${nginx_port_line:-<empty>}"
    nginx_container="$(compose_cmd ps -q nginx | head -n1 || true)"
    if [[ -n "$nginx_container" ]]; then
      echo "[selenium-grid] waiting for nginx to respond..."
      for i in $(seq 1 30); do
        if docker run --rm --network "container:${nginx_container}" curlimages/curl:8.24.0@sha256:7e4453d5b75226300a567e6b7b865d8c0da503d1550bbf5cd57849d69c8d9d4c -sSf http://localhost/table/ >/dev/null 2>&1; then
          echo "[selenium-grid] nginx is ready"
          break
        fi
        sleep 1
      done
    fi
    if [[ -n "$nginx_port_line" ]]; then
      nginx_port="${nginx_port_line##*:}"
    else
      nginx_port="80"
    fi
    echo "[selenium-grid] probe from selenium-node-docker:"
    docker exec "$node_container" sh -lc "wget -S -O- http://host.docker.internal:${nginx_port}/table/ 2>&1 | head -c 300; echo \" rc=\$?\""
    docker exec "$node_container" sh -lc "wget -S -O- http://nginx:80/table/ 2>&1 | head -c 300; echo \" rc=\$?\""
  fi
fi
