#!/usr/bin/env bash
# DB 덤프를 S3 에 올린다. EC2 에서 cron 으로 매일 실행:  0 18 * * * /home/ubuntu/backend-dq/deploy/backup.sh  (UTC 18시 = KST 03시)
set -euo pipefail
cd "$(dirname "$0")"
set -a; source .env; set +a
STAMP=$(date -u +%Y%m%dT%H%M%SZ)
FILE="/tmp/dq-${STAMP}.sql.gz"
docker compose -f compose.prod.yaml exec -T postgres pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB" | gzip > "$FILE"
aws s3 cp "$FILE" "s3://${S3_BUCKET}/backups/dq-${STAMP}.sql.gz" --region "$AWS_REGION"
rm -f "$FILE"
# 30일 지난 백업 정리
aws s3 ls "s3://${S3_BUCKET}/backups/" --region "$AWS_REGION" | awk '{print $4}' | while read -r key; do
  [ -z "$key" ] && continue
  d=$(echo "$key" | sed -E 's/dq-([0-9]{8})T.*/\1/')
  if [ "$d" -lt "$(date -u -d '30 days ago' +%Y%m%d 2>/dev/null || date -u -v-30d +%Y%m%d)" ]; then
    aws s3 rm "s3://${S3_BUCKET}/backups/${key}" --region "$AWS_REGION"
  fi
done
echo "backup done: ${STAMP}"
