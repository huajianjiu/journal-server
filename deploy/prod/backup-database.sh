#!/usr/bin/env bash

set -Eeuo pipefail

readonly service_dir="${JOURNAL_PROD_SERVICE_DIR:-/srv/journal-prod}"
readonly backup_dir="${JOURNAL_PROD_BACKUP_DIR:-/srv/journal-backups/mysql}"
readonly compose_project="${JOURNAL_MYSQL_COMPOSE_PROJECT:-jiyun-walnut-prod}"
readonly database="${JOURNAL_BACKUP_DB:-journal}"

if [[ "${EUID}" -ne 0 ]]; then
  echo 'Run the production backup through sudo.' >&2
  exit 77
fi

cd "$service_dir"
test -f .env

readonly mysql_container="$(
  docker ps -q \
    --filter "label=com.docker.compose.project=${compose_project}" \
    --filter 'label=com.docker.compose.service=mysql' \
    | head -n 1
)"
if [[ -z "$mysql_container" ]]; then
  echo "MySQL container not found for Compose project ${compose_project}." >&2
  exit 66
fi

install -d -o root -g root -m 0700 "$backup_dir"

readonly timestamp="$(date -u +%Y%m%dT%H%M%SZ)"
readonly final_file="${backup_dir}/journal-${timestamp}.sql.gz"
readonly temporary_file="${final_file}.incomplete"

cleanup() {
  unlink "$temporary_file" 2>/dev/null || true
}
trap cleanup EXIT

docker exec "$mysql_container" sh -ec '
  MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump \
    --user=root \
    --single-transaction \
    --routines \
    --triggers \
    --events \
    --set-gtid-purged=OFF \
    "$1"
' _ "$database" | gzip -9 > "$temporary_file"

gzip --test "$temporary_file"
chmod 600 "$temporary_file"
mv "$temporary_file" "$final_file"
trap - EXIT

echo "Database backup created: ${final_file}"
