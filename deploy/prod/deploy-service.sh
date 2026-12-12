#!/usr/bin/env bash

set -Eeuo pipefail

readonly service_dir="${JOURNAL_PROD_SERVICE_DIR:-/srv/journal-prod}"
readonly lock_file="${service_dir}/.deploy.lock"
readonly service="${1:-}"
readonly image_tag="${2:-}"
readonly image_variable='JOURNAL_API_IMAGE'
readonly image_repository='ccr.ccs.tencentyun.com/jiyun-walnut/jiyun-walnut-api'

if [[ "$service" != 'journal-api' ]]; then
  echo "Unsupported service: ${service}" >&2
  exit 64
fi
if [[ ! "$image_tag" =~ ^journal-prod-[0-9]+-[0-9a-f]{12}$ ]]; then
  echo "Invalid immutable production image tag: ${image_tag}" >&2
  exit 64
fi

cd "$service_dir"
test -f docker-compose.yml
test -f .env

exec 9>"$lock_file"
flock --wait 300 9

current_image="$(sed -n "s/^${image_variable}=//p" .env)"
if [[ -z "$current_image" ]]; then
  echo "${image_variable} is missing from ${service_dir}/.env" >&2
  exit 65
fi

readonly next_image="${image_repository}:${image_tag}"
readonly backup_file="$(mktemp "${service_dir}/.env.before-deploy.XXXXXX")"
readonly next_env="$(mktemp "${service_dir}/.env.next.XXXXXX")"
cp --preserve=mode .env "$backup_file"

cleanup() {
  unlink "$next_env" 2>/dev/null || true
}
trap cleanup EXIT

write_image() {
  local image="$1"
  awk -v key="$image_variable" -v value="$image" '
    BEGIN { replaced = 0 }
    index($0, key "=") == 1 {
      print key "=" value
      replaced = 1
      next
    }
    { print }
    END {
      if (!replaced) exit 42
    }
  ' .env > "$next_env"
  chmod --reference=.env "$next_env"
  mv "$next_env" .env
}

wait_until_healthy() {
  local container_id status health_url port
  port="$(sed -n 's/^JOURNAL_API_HOST_PORT=//p' .env)"
  port="${port:-18082}"
  health_url="http://127.0.0.1:${port}/api/system/version"

  for _ in $(seq 1 150); do
    container_id="$(docker compose ps --quiet "$service")"
    if [[ -n "$container_id" ]]; then
      status="$(
        docker inspect \
          --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' \
          "$container_id"
      )"
      case "$status" in
        healthy)
          if curl --fail --silent --show-error --max-time 5 "$health_url" >/dev/null; then
            return 0
          fi
          ;;
        unhealthy|exited|dead)
          return 1
          ;;
      esac
    fi
    sleep 2
  done
  return 1
}

deploy_image() {
  docker compose pull "$service"
  docker compose up --detach --no-deps --force-recreate --pull never "$service"
  wait_until_healthy
}

"$service_dir/backup-database.sh"

echo "Deploying ${service} image ${next_image}"
write_image "$next_image"

if deploy_image; then
  unlink "$backup_file"
  echo "Deployment succeeded: ${service} -> ${next_image}"
  exit 0
fi

echo "Deployment failed; restoring ${service} image ${current_image}" >&2
docker compose logs --no-color --tail=120 "$service" >&2 || true
cp --preserve=mode "$backup_file" .env
unlink "$backup_file"

if deploy_image; then
  echo "Application rollback succeeded: ${service} -> ${current_image}" >&2
  echo 'Flyway migrations are forward-only and were not reverted.' >&2
  exit 1
fi

echo 'Rollback failed; manual recovery is required.' >&2
docker compose logs --no-color --tail=120 "$service" >&2 || true
exit 2
