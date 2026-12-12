#!/usr/bin/env bash

set -Eeuo pipefail

export PATH='/usr/local/bin:/usr/bin:/bin'

read -r action argument1 argument2 extra <<< "${SSH_ORIGINAL_COMMAND:-}"
case "$action" in
  deploy)
    if [[ "${argument1:-}" != 'journal-api' || -z "${argument2:-}" || -n "${extra:-}" ]]; then
      echo 'Only deploy journal-api <immutable-production-tag> is allowed.' >&2
      exit 64
    fi
    exec sudo -n /srv/journal-prod/deploy-service.sh "$argument1" "$argument2"
    ;;
  registry-login)
    if [[ ! "${argument1:-}" =~ ^[0-9]+$ || -n "${argument2:-}" || -n "${extra:-}" ]]; then
      echo 'Only registry-login <numeric-tcr-username> is allowed.' >&2
      exit 64
    fi
    exec sudo -n docker login ccr.ccs.tencentyun.com \
      --username "$argument1" \
      --password-stdin
    ;;
  *)
    echo 'Only deploy or registry-login production operations are allowed.' >&2
    exit 64
    ;;
esac
