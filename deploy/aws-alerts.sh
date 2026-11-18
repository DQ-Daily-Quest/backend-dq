#!/usr/bin/env bash
# 서버 장애 알림 (CloudShell 에서 1회 실행, 멱등). 사용: bash aws-alerts.sh you@example.com
# 만드는 것:
#   1) SNS 토픽 dq-alerts + 이메일 구독 (메일의 "Confirm subscription" 을 눌러야 알림이 온다)
#   2) Route 53 HTTPS 헬스체크: 30초마다 /api/v1/health 를 전 세계에서 호출, "UP" 문자열 확인 (월 약 1.5달러)
#   3) CloudWatch 알람 (us-east-1, Route53 지표가 거기 있음): 1~2분 연속 실패 시 메일, 복구 시에도 메일
#   4) EC2 상태 검사 알람 (서울): 인스턴스/시스템 상태 실패 시 메일
set -euo pipefail

EMAIL="${1:?사용법: bash aws-alerts.sh <알림 받을 이메일>}"
REGION=ap-northeast-2
INSTANCE_ID=i-0d7dae37ddb13bcd9
DOMAIN=54-116-59-224.sslip.io
HEALTH_PATH=/api/v1/health

ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)

echo "== 1. SNS topics (서울 + us-east-1) =="
TOPIC_SEOUL=$(aws sns create-topic --name dq-alerts --region "$REGION" --query TopicArn --output text)
TOPIC_USE1=$(aws sns create-topic --name dq-alerts --region us-east-1 --query TopicArn --output text)
for T in "$TOPIC_SEOUL:$REGION" "$TOPIC_USE1:us-east-1"; do
  ARN="${T%:*}"; R="${T##*:}"
  if ! aws sns list-subscriptions-by-topic --topic-arn "$ARN" --region "$R" --query "Subscriptions[?Endpoint=='$EMAIL']" --output text | grep -q .; then
    aws sns subscribe --topic-arn "$ARN" --protocol email --notification-endpoint "$EMAIL" --region "$R" >/dev/null
    echo "구독 요청 보냄 ($R) → 메일함에서 Confirm subscription 클릭"
  fi
done

echo "== 2. Route 53 health check =="
HC_ID=$(aws route53 list-health-checks --query "HealthChecks[?HealthCheckConfig.FullyQualifiedDomainName=='$DOMAIN' && HealthCheckConfig.ResourcePath=='$HEALTH_PATH'].Id | [0]" --output text)
if [ -z "$HC_ID" ] || [ "$HC_ID" = "None" ]; then
  HC_ID=$(aws route53 create-health-check --caller-reference "dq-api-$(date +%s)" --health-check-config \
    "Type=HTTPS_STR_MATCH,FullyQualifiedDomainName=$DOMAIN,Port=443,ResourcePath=$HEALTH_PATH,SearchString=UP,RequestInterval=30,FailureThreshold=3,EnableSNI=true,MeasureLatency=false" \
    --query HealthCheck.Id --output text)
  aws route53 change-tags-for-resource --resource-type healthcheck --resource-id "$HC_ID" --add-tags Key=Name,Value=dq-api-health >/dev/null
fi
echo "health check: $HC_ID"

echo "== 3. CloudWatch alarm on health check (us-east-1) =="
aws cloudwatch put-metric-alarm --region us-east-1 \
  --alarm-name "dq-api-health-DOWN" \
  --alarm-description "https://$DOMAIN$HEALTH_PATH 가 UP 을 돌려주지 않음" \
  --namespace AWS/Route53 --metric-name HealthCheckStatus \
  --dimensions Name=HealthCheckId,Value="$HC_ID" \
  --statistic Minimum --period 60 --evaluation-periods 2 --threshold 1 \
  --comparison-operator LessThanThreshold --treat-missing-data breaching \
  --alarm-actions "$TOPIC_USE1" --ok-actions "$TOPIC_USE1"

echo "== 4. EC2 status check alarm (서울) =="
aws cloudwatch put-metric-alarm --region "$REGION" \
  --alarm-name "dq-api-ec2-status-FAILED" \
  --alarm-description "EC2 $INSTANCE_ID 인스턴스/시스템 상태 검사 실패" \
  --namespace AWS/EC2 --metric-name StatusCheckFailed \
  --dimensions Name=InstanceId,Value="$INSTANCE_ID" \
  --statistic Maximum --period 60 --evaluation-periods 2 --threshold 0 \
  --comparison-operator GreaterThanThreshold --treat-missing-data notBreaching \
  --alarm-actions "$TOPIC_SEOUL" --ok-actions "$TOPIC_SEOUL"

echo
echo "================ DONE ================"
echo "메일함에서 'AWS Notification - Subscription Confirmation' 2통(서울, us-east-1)의 Confirm subscription 을 눌러야 알림이 옵니다."
echo "확인: https://us-east-1.console.aws.amazon.com/cloudwatch/home?region=us-east-1#alarmsV2:  (dq-api-health-DOWN 이 몇 분 뒤 OK 로 바뀌면 정상)"
