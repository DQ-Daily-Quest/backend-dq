#!/usr/bin/env bash
# 서버에서 최신 이미지로 갱신. GitHub Actions 가 SSM 으로 호출하고, 수동으로도 실행 가능: ./update.sh
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a
REGISTRY="${APP_IMAGE%%/*}"
if [[ "$REGISTRY" == *.dkr.ecr.* ]]; then
  REGION=$(echo "$REGISTRY" | sed -E 's/.*\.dkr\.ecr\.([a-z0-9-]+)\.amazonaws\.com/\1/')
  aws ecr get-login-password --region "$REGION" | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
fi
git pull -q --ff-only || true
docker compose -f compose.prod.yaml pull -q app
docker compose -f compose.prod.yaml up -d --remove-orphans
docker image prune -f >/dev/null
for i in $(seq 1 40); do
  if curl -fsS http://localhost/api/v1/health >/dev/null 2>&1 || curl -fsS -k https://localhost/api/v1/health -H "Host: ${DOMAIN}" >/dev/null 2>&1; then
    echo "healthy after ~$((i*3))s"; docker compose -f compose.prod.yaml ps --format "{{.Name}} {{.Status}}"; exit 0
  fi
  sleep 3
done
echo "app did not become healthy"; docker compose -f compose.prod.yaml logs --tail 50 app; exit 1
