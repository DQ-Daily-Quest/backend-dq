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
# 배포 파일(compose.prod.yaml, update.sh, Caddyfile)은 GitHub Actions 가 SSM 으로 직접 내려준다. 서버는 git 에 접근하지 않는다.
docker compose -f compose.prod.yaml pull -q app
docker compose -f compose.prod.yaml up -d --remove-orphans
docker image prune -f >/dev/null
# 헬스 확인은 반드시 앱까지 도달해야 한다. http:// 는 Caddy 가 308 로 리다이렉트만 하므로(curl -f 는 3xx 를 성공으로 봄) 쓰지 않는다.
# --resolve 로 도메인을 127.0.0.1 에 고정해 SNI·인증서 검증을 그대로 거친 HTTPS 요청을 보낸다.
for i in $(seq 1 60); do
  if curl -fsS --max-time 5 --resolve "${DOMAIN}:443:127.0.0.1" "https://${DOMAIN}/api/v1/health" 2>/dev/null | grep -q '"status":"UP"'; then
    echo "healthy after ~$((i*3))s"; docker compose -f compose.prod.yaml ps --format "{{.Name}} {{.Status}}"
    exit 0
  fi
  sleep 3
done
echo "app did not become healthy"; docker compose -f compose.prod.yaml logs --tail 50 app; exit 1
