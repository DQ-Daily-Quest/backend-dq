#!/usr/bin/env bash
# AWS CloudShell 에서 한 번 실행하는 부트스트랩 (멱등: 다시 실행해도 안전)
# 만드는 것:
#   1) ECR 비공개 저장소 backend-dq (+ 최근 10개만 보관하는 수명주기 정책)
#   2) GitHub Actions OIDC 공급자 + 배포 역할 dq-github-deploy (main 브랜치만 사용 가능)
#      권한: ECR 푸시, 이 EC2 인스턴스에 SSM 명령 실행
#   3) EC2 역할 dq-ec2-role 에 SSM 에이전트 권한 + ECR 읽기 권한 추가
set -euo pipefail

REGION=ap-northeast-2
REPO_NAME=backend-dq
GITHUB_ORG=DQ-Daily-Quest
GITHUB_REPO=backend-dq
# GitHub 는 이 저장소에 "불변 subject" 를 쓴다: sub = repo:<org>@<orgId>/<repo>@<repoId>:ref:...
# 확인: gh api /repos/$GITHUB_ORG/$GITHUB_REPO/actions/oidc/customization/sub  (sub_claim_prefix)
GITHUB_ORG_ID=351916964
GITHUB_REPO_ID=1449890006
EC2_ROLE=dq-ec2-role
INSTANCE_ID=i-0d7dae37ddb13bcd9
DEPLOY_ROLE=dq-github-deploy

ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
echo "account: $ACCOUNT_ID"

echo "== 1. ECR repository =="
aws ecr describe-repositories --repository-names "$REPO_NAME" --region "$REGION" >/dev/null 2>&1 \
  || aws ecr create-repository --repository-name "$REPO_NAME" --region "$REGION" \
       --image-scanning-configuration scanOnPush=true --image-tag-mutability MUTABLE >/dev/null
aws ecr put-lifecycle-policy --repository-name "$REPO_NAME" --region "$REGION" --lifecycle-policy-text '{
  "rules": [{"rulePriority": 1, "description": "keep last 10 images", "selection": {"tagStatus": "any", "countType": "imageCountMoreThan", "countNumber": 10}, "action": {"type": "expire"}}]
}' >/dev/null
ECR_URI="$ACCOUNT_ID.dkr.ecr.$REGION.amazonaws.com/$REPO_NAME"
echo "ecr: $ECR_URI"

echo "== 2. GitHub OIDC provider + deploy role =="
OIDC_ARN="arn:aws:iam::$ACCOUNT_ID:oidc-provider/token.actions.githubusercontent.com"
aws iam get-open-id-connect-provider --open-id-connect-provider-arn "$OIDC_ARN" >/dev/null 2>&1 \
  || aws iam create-open-id-connect-provider --url https://token.actions.githubusercontent.com \
       --client-id-list sts.amazonaws.com \
       --thumbprint-list 6938fd4d98bab03faadb97b34396831e3780aea1 1c58a3a8518e8759bf075b76b750d4f2df264fcd >/dev/null

TRUST=$(cat <<JSON
{
  "Version": "2012-10-17",
  "Statement": [{
    "Effect": "Allow",
    "Principal": {"Federated": "$OIDC_ARN"},
    "Action": "sts:AssumeRoleWithWebIdentity",
    "Condition": {
      "StringEquals": {"token.actions.githubusercontent.com:aud": "sts.amazonaws.com"},
      "StringLike": {"token.actions.githubusercontent.com:sub": "repo:$GITHUB_ORG@$GITHUB_ORG_ID/$GITHUB_REPO@$GITHUB_REPO_ID:ref:refs/heads/main"}
    }
  }]
}
JSON
)
if aws iam get-role --role-name "$DEPLOY_ROLE" >/dev/null 2>&1; then
  aws iam update-assume-role-policy --role-name "$DEPLOY_ROLE" --policy-document "$TRUST"
else
  aws iam create-role --role-name "$DEPLOY_ROLE" --assume-role-policy-document "$TRUST" \
    --description "GitHub Actions (backend-dq main) : ECR push + SSM deploy" >/dev/null
fi

aws iam put-role-policy --role-name "$DEPLOY_ROLE" --policy-name dq-deploy-permissions --policy-document "$(cat <<JSON
{
  "Version": "2012-10-17",
  "Statement": [
    {"Effect": "Allow", "Action": "ecr:GetAuthorizationToken", "Resource": "*"},
    {"Effect": "Allow", "Action": [
        "ecr:BatchCheckLayerAvailability", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage",
        "ecr:InitiateLayerUpload", "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage", "ecr:DescribeImages"],
     "Resource": "arn:aws:ecr:$REGION:$ACCOUNT_ID:repository/$REPO_NAME"},
    {"Effect": "Allow", "Action": "ssm:SendCommand",
     "Resource": ["arn:aws:ec2:$REGION:$ACCOUNT_ID:instance/$INSTANCE_ID", "arn:aws:ssm:$REGION::document/AWS-RunShellScript"]},
    {"Effect": "Allow", "Action": ["ssm:GetCommandInvocation", "ssm:ListCommandInvocations", "ssm:ListCommands"], "Resource": "*"}
  ]
}
JSON
)"
DEPLOY_ROLE_ARN=$(aws iam get-role --role-name "$DEPLOY_ROLE" --query Role.Arn --output text)

echo "== 3. EC2 role: SSM + ECR pull =="
aws iam attach-role-policy --role-name "$EC2_ROLE" --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam put-role-policy --role-name "$EC2_ROLE" --policy-name dq-ecr-pull --policy-document "$(cat <<JSON
{
  "Version": "2012-10-17",
  "Statement": [
    {"Effect": "Allow", "Action": "ecr:GetAuthorizationToken", "Resource": "*"},
    {"Effect": "Allow", "Action": ["ecr:BatchCheckLayerAvailability", "ecr:GetDownloadUrlForLayer", "ecr:BatchGetImage"],
     "Resource": "arn:aws:ecr:$REGION:$ACCOUNT_ID:repository/$REPO_NAME"}
  ]
}
JSON
)"

echo
echo "================ DONE ================"
echo "AWS_ACCOUNT_ID      = $ACCOUNT_ID"
echo "ECR_IMAGE           = $ECR_URI"
echo "AWS_DEPLOY_ROLE_ARN = $DEPLOY_ROLE_ARN"
echo "위 세 줄을 복사해서 전달하세요. (비밀값 아님)"
