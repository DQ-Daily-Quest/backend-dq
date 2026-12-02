# 배포 가이드 (AWS, EC2 1대)

목표 구성: **EC2 1대**에 Docker Compose 로 `Caddy(HTTPS) → Spring app → PostgreSQL` 을 띄우고, 업로드 파일은 **S3** 에 저장한다.
이미지는 **ECR(비공개)** 에 두고, GitHub Actions 는 **OIDC 임시 자격 증명**으로 ECR 푸시 → **SSM** 으로 서버 갱신을 호출한다. GitHub 에 SSH 키나 AWS 액세스 키를 저장하지 않는다.
AWS Free 플랜 크레딧(100~200달러, 가입 후 6개월) 안에서 월 20달러 이하로 운영하는 것을 전제로 한다.

```
인터넷 ──443──▶ Caddy ──8080──▶ app(Spring, prod 프로필) ──5432──▶ postgres
                                  └──────────────────────────▶ S3 (업로드 파일)
```

## 0. 코드 쪽에 이미 준비된 것

| 파일 | 역할 |
|---|---|
| `Dockerfile` | 2단계 빌드(JDK 17 → JRE), 비루트 실행 |
| `deploy/compose.prod.yaml` | caddy / app / postgres 3개 컨테이너 |
| `deploy/Caddyfile` | `DOMAIN` 으로 Let's Encrypt 자동 발급 |
| `deploy/.env.example` | 운영 환경변수 템플릿 (`.env` 로 복사해 사용, 커밋 금지) |
| `deploy/backup.sh` | 매일 `pg_dump` → S3 `backups/` 업로드, 30일 보관 |
| `.github/workflows/ci.yml` | PR·main 푸시 시 테스트 |
| `.github/workflows/deploy.yml` | main 병합 시 멀티아키 이미지 빌드 → ECR 푸시 → SSM 으로 배포 파일 전달 후 `update.sh` 실행 |
| `deploy/update.sh` | 서버에서 ECR 로그인 → pull → up → 헬스 확인 (수동 실행도 가능) |
| `deploy/aws-bootstrap.sh` | CloudShell 에서 1회: ECR 저장소, GitHub OIDC 공급자·배포 역할, EC2 역할에 SSM/ECR 권한 |
| `deploy/aws-alerts.sh` | CloudShell 에서 1회: 장애 알림 (SNS 메일, Route 53 HTTPS 헬스체크 + CloudWatch 알람, EC2 상태 검사 알람) |
| `application.yml` prod 프로필 | 비밀값 환경변수 필수, Swagger 기본 OFF, 프록시 헤더 신뢰 |
| `S3StorageService` | `UPLOAD_TYPE=s3` 이면 S3 에 저장 (자격 증명은 EC2 인스턴스 역할) |

## 1. AWS 콘솔에서 만들 것 (순서대로)

리전은 항상 **아시아 태평양 (서울) ap-northeast-2** 인지 확인한다.

### 1-1. 루트 MFA (배포 전 필수)
우측 상단 계정 → **보안 자격 증명** → MFA 디바이스 할당 → 인증 관리자 앱.

### 1-2. 예산 알림 (Budgets)
Billing → Budgets → 템플릿 "제로 지출 예산" 또는 월 20달러 예산, 알림 메일 등록. (Free 플랜 크레딧 +20달러 활동)

### 1-3. S3 버킷
- S3 → 버킷 만들기. 이름 예: `dq-uploads-prod` (전 세계 유일해야 하므로 겹치면 뒤에 숫자).
- 리전 서울. **퍼블릭 액세스 차단 설정**에서 "모든 퍼블릭 액세스 차단" 을 **해제** (업로드 파일을 앱이 URL 로 바로 읽기 때문).
- 만든 뒤 **권한 → 버킷 정책** 에 아래를 넣는다 (`backups/` 는 공개되지 않는다).

```json
{
  "Version": "2012-10-17",
  "Statement": [{
    "Sid": "PublicReadUploads",
    "Effect": "Allow",
    "Principal": "*",
    "Action": "s3:GetObject",
    "Resource": [
      "arn:aws:s3:::dq-uploads-prod/proofs/*",
      "arn:aws:s3:::dq-uploads-prod/rooms/*",
      "arn:aws:s3:::dq-uploads-prod/items/*"
    ]
  }]
}
```

### 1-4. EC2 용 IAM 역할
- IAM → 역할 → 역할 만들기 → 신뢰할 수 있는 엔터티 **AWS 서비스 / EC2**.
- 권한은 인라인 정책으로 버킷 하나만 허용:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    { "Effect": "Allow", "Action": ["s3:PutObject", "s3:GetObject", "s3:DeleteObject"], "Resource": "arn:aws:s3:::dq-uploads-prod/*" },
    { "Effect": "Allow", "Action": ["s3:ListBucket"], "Resource": "arn:aws:s3:::dq-uploads-prod" }
  ]
}
```
- 역할 이름 예: `dq-ec2-role`. 이 역할을 쓰면 서버에 액세스 키를 둘 필요가 없다.

### 1-5. EC2 인스턴스
- EC2 → 인스턴스 시작.
  - 이름 `dq-api`
  - AMI: **Ubuntu Server 24.04 LTS (arm64)**
  - 인스턴스 유형: **t4g.small** (2 vCPU, 2GB). Free 플랜 크레딧으로 월 약 15달러.
  - 키 페어: 새로 생성(`dq-api-key`, .pem 다운로드 → 잃어버리면 접속 불가, 안전한 곳 보관)
  - 네트워크: 보안 그룹 새로 생성. 인바운드 **SSH 22 (내 IP)**, **HTTP 80 (0.0.0.0/0)**, **HTTPS 443 (0.0.0.0/0)**
  - 스토리지: 20GB gp3
  - 고급 세부 정보 → **IAM 인스턴스 프로파일**: `dq-ec2-role`
- 시작 후 **탄력적 IP** 를 하나 할당해서 인스턴스에 연결한다 (재부팅해도 IP 유지. 연결된 상태면 무료).

### 1-5b. ECR·OIDC·SSM 권한 (CloudShell 1회)
콘솔 좌하단 **CloudShell** 을 열고 `deploy/aws-bootstrap.sh` 내용을 붙여 넣어 실행한다. 출력되는 `AWS_ACCOUNT_ID`, `ECR_IMAGE`, `AWS_DEPLOY_ROLE_ARN` 을 3장에서 쓴다.
스크립트는 멱등이라 다시 실행해도 안전하다. 인스턴스 ID 가 바뀌면 스크립트 상단 `INSTANCE_ID` 를 고친다.

### 1-5c. 장애 알림 (CloudShell 1회)
`bash aws-alerts.sh <이메일>` 을 실행하고 메일의 **Confirm subscription** 2통을 누른다.
- Route 53 가 30초마다 전 세계에서 `/api/v1/health` 를 호출해 `UP` 을 확인한다 (월 약 1.5달러). 2분 연속 실패하면 `dq-api-health-DOWN` 알람 메일, 복구되면 OK 메일.
- EC2 상태 검사 실패(하드웨어·네트워크)는 `dq-api-ec2-status-FAILED` 알람.
- 알람 상태 확인: CloudWatch(us-east-1) → 경보. Route 53 지표는 us-east-1 에만 있어 알람도 거기 둔다.

### 1-6. 도메인
- 도메인이 있으면 A 레코드를 탄력적 IP 로.
- 정식 도메인은 `playdailyquest.com` (Route 53, 2026-12-02 등록, 자동 갱신 꺼짐, 만료 2027-12-02). `api.playdailyquest.com` → 이 서버(Caddyfile 에 직접 적혀 있음), `playdailyquest.com`·`www` → GitHub Pages(안내 페이지). 처음 쓰던 `sslip.io` 주소도 `.env` 의 `DOMAIN` 으로 계속 열어 둔다.
- 없으면 임시로 `sslip.io` 를 쓴다: IP 가 `3.35.1.2` 이면 `DOMAIN=3-35-1-2.sslip.io`. Let's Encrypt 인증서가 정상 발급된다.

## 2. 서버 초기 설정 (SSH 접속 후 1회)

```bash
ssh -i dq-api-key.pem ubuntu@<탄력적 IP>

# Docker 설치
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu && newgrp docker

# AWS CLI (백업 스크립트용)
sudo apt-get update && sudo apt-get install -y unzip
curl "https://awscli.amazonaws.com/awscli-exe-linux-aarch64.zip" -o awscliv2.zip && unzip -q awscliv2.zip && sudo ./aws/install

# 배포 폴더 만들기. 서버는 저장소에 접근하지 않는다: compose.prod.yaml / update.sh / Caddyfile / backup.sh 는
# GitHub Actions 가 배포할 때마다 SSM 으로 내려준다. 첫 1회만 로컬에서 scp 로 복사한다.
#   (로컬)  scp -i dq-api-key.pem deploy/compose.prod.yaml deploy/update.sh deploy/Caddyfile deploy/backup.sh deploy/.env.example ubuntu@<IP>:~/backend-dq/deploy/
mkdir -p ~/backend-dq/deploy
cd ~/backend-dq/deploy
cp .env.example .env
nano .env        # DOMAIN, APP_IMAGE(ECR_IMAGE 값), POSTGRES_PASSWORD, JWT_SECRET(openssl rand -base64 48), S3_BUCKET, UPLOAD_BASE_URL 채우기

# 첫 기동 (ECR 로그인 → pull → up → 헬스 확인까지 자동)
./update.sh

# 백업 cron (KST 03:00)
(crontab -l 2>/dev/null; echo "0 18 * * * /home/ubuntu/backend-dq/deploy/backup.sh >> /home/ubuntu/backup.log 2>&1") | crontab -
```

확인: `curl https://<DOMAIN>/api/v1/health` 가 `{"status":"UP"}` 이면 끝.

`/api/v1/health` 는 DB 연결까지 확인한다. DB 에 닿지 못하면 503 + `DOWN` 이라 Route 53 알람과 배포 스크립트가 함께 감지한다.

### 메모리

- 서버 2GB 중 앱 컨테이너 상한은 1,200MB(`compose.prod.yaml` 의 `mem_limit`), 자바 힙은 그 55%. 힙이 바닥나면 JVM 이 종료되고 Docker 가 다시 띄운다.
- 호스트에 1GB 스왑 파일(`/swapfile`)을 둔다: `sudo fallocate -l 1G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile && echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab`

### 롤백

배포할 때마다 이미지가 `:<커밋 SHA>` 태그로도 올라간다. 되돌리려면 서버 `.env` 의 `APP_IMAGE` 끝을 `:latest` 대신 이전 커밋 SHA 로 바꾸고 `./update.sh` 를 실행한다. 고친 뒤에는 `:latest` 로 되돌린다.

## 3. GitHub 쪽 설정 (자동 배포)

저장소 **Settings → Secrets and variables → Actions → Variables** 에 세 개만 넣는다. Secrets 는 없다.
- `AWS_ACCOUNT_ID` = bootstrap 출력값 (12자리)
- `AWS_DEPLOY_ROLE_ARN` = `arn:aws:iam::<ACCOUNT_ID>:role/dq-github-deploy`
- `EC2_INSTANCE_ID` = `i-...` (비우면 이미지 빌드·푸시만 하고 서버 갱신은 건너뜀)

이후 main 에 병합될 때마다 ECR 에 이미지가 올라가고 SSM 이 서버에서 `update.sh` 를 실행한다. 수동 실행은 Actions → Deploy → Run workflow.
배포 역할은 main 브랜치 토큰만 맡을 수 있어 다른 브랜치·포크에서는 동작하지 않는다. 이 저장소는 GitHub 의 불변 subject(`repo:<org>@<orgId>/<repo>@<repoId>:ref:refs/heads/main`)를 쓰므로 신뢰 정책도 그 형식이다. 값 확인: `gh api /repos/DQ-Daily-Quest/backend-dq/actions/oidc/customization/sub`.

## 4. 운영 중 자주 쓰는 명령

```bash
cd ~/backend-dq/deploy
docker compose -f compose.prod.yaml ps                 # 상태
docker compose -f compose.prod.yaml logs -f app        # 앱 로그
./update.sh                                            # 수동 업데이트 (ECR 로그인 포함)
docker compose -f compose.prod.yaml exec postgres psql -U dq dq                            # DB 접속
./backup.sh                                            # 즉시 백업
```

## 5. 비용·보안 체크리스트

- [ ] 루트 MFA, Budgets 알림, 장애 알림(aws-alerts.sh) 메일 구독 확인
- [ ] 보안 그룹 SSH 는 내 IP 만 (SSM 세션이 되면 22 번은 닫아도 됨: 콘솔 → 인스턴스 → 연결 → Session Manager)
- [ ] `.env` 는 서버에만, 커밋 금지. `JWT_SECRET` 은 로컬 기본값과 다르게
- [ ] Swagger 는 `SWAGGER_ENABLED=false` (프론트가 볼 땐 잠깐 true 로 켰다가 끈다)
- [ ] 푸시: Firebase 서비스 계정 JSON 을 `deploy/secrets/firebase.json` 에 두고 **컨테이너 사용자(uid 1001) 소유**로 만든다: `sudo chown -R 1001:1001 deploy/secrets && sudo chmod 700 deploy/secrets && sudo chmod 600 deploy/secrets/firebase.json`. `.env` 에 `FCM_CREDENTIALS_PATH=/app/secrets/firebase.json`. 기동 로그에 `FCM 푸시 활성화` 가 찍히면 정상
- [ ] 메일: `.env` 에 `MAIL_USERNAME`(Gmail 주소), `MAIL_PASSWORD`(앱 비밀번호 16자리, 공백 없이)를 넣고 `./update.sh`. 기동 로그에 `메일 발송 활성화` 가 찍히면 정상. 없으면 비밀번호 재설정 요청이 503 으로 응답
- [ ] 신고 알림: `.env` 에 `MODERATION_NOTIFY_EMAIL`(신고를 받을 운영자 주소)을 넣고 `./update.sh`. 없으면 신고는 DB(`reports`)와 로그(`신고 접수`)에만 남는다. 처리 후 `reports.status` 를 `RESOLVED`·`DISMISSED` 로 바꾼다
- [ ] 신고 보관 기한: 개인정보처리방침에 **1년 보관 후 삭제**라고 적었다. 자동 삭제는 없으므로 주기적으로 지운다: `delete from reports where created_at < now() - interval '1 year';`
- [ ] 서버에는 git 자격 증명·배포 키가 없어야 정상 (배포 파일은 Actions 가 SSM 으로 전달)
- [ ] GHCR 패키지는 쓰지 않음: 조직 설정 Packages → Container creation 의 Public 허용은 다시 끈다
- [ ] Free 플랜 만료일(가입 후 6개월) 전에 유료 전환 여부 결정
- [ ] 월 1회 백업 파일로 복구 테스트: `gunzip -c dq-xxx.sql.gz | docker compose -f compose.prod.yaml exec -T postgres psql -U dq dq`
