<div align="center">

<img alt="Daily Quest 아이콘" src="docs/images/app-icon.png" width="160" />

# Daily Quest — Backend

**친구들과 방을 만들고, 매일 미션을 인증하고, 보상으로 내 방과 아바타를 꾸미는 소셜 습관 앱**

Team JJJ · 백엔드 담당 임정원

</div>

> [!NOTE]
> 2026년 2학기 모바일 앱 프로젝트로 개발해 Google Play에 출시(2026-12-03)했고, 학기를 마치며 2026-12-31에 서비스를 종료했습니다.
> 운영 서버와 스토어 페이지는 내려갔으며, 이 저장소는 코드 기록으로 남겨 둡니다.

## 📌 프로젝트 개요

**Daily Quest**는 친구들과 함께 방(Room)에 모여 매일 미션을 수행하고, 사진·영상으로 인증하면 방 멤버가 승인해 주는 습관 형성 앱입니다.
승인된 인증으로 코인과 연속 달성(스트릭) 보너스를 받고, 상점에서 아이템을 사서 3D 아바타와 방을 꾸밀 수 있습니다.

이 레포지토리는 Daily Quest의 **백엔드(Spring Boot + Kotlin) 서버**로,
Android 앱에 인증, 방, 미션, 인증 제출, 보상, 꾸미기, 알림, 신고·차단 API를 제공합니다.

> Android 앱과 소개 사이트는 별도 레포지토리로 운영했습니다.

## ✨ 주요 기능

| 도메인 | 설명 |
|--------|------|
| **인증 (auth)** | 이메일 회원가입·로그인, Google/Kakao 소셜 로그인, JWT(Access 30분 / Refresh 7일) 재발급·로그아웃, 메일 인증번호 기반 비밀번호 재설정 |
| **사용자 (user)** | 내 정보 조회·수정, 아바타 착용, 성별·언어 설정, 보유 아이템·코인 내역, FCM 토큰 등록, 회원 탈퇴(올린 인증·파일 삭제) |
| **방 (room)** | 방 생성·수정·삭제, 공개 방 목록(조회수순), 초대 코드 참여, 멤버 조회·내보내기, 방장 위임 |
| **미션 (mission)** | 방 미션 생성·수정·삭제, 오늘의 미션, 특정 멤버 지정 미션, 미션 템플릿 |
| **인증 제출 (proof)** | 사진·5초 이하 영상 업로드(S3), 승인·거절 투표, 이모지 반응, 방 피드, 승인 대기 목록 |
| **보상·상점 (reward)** | 승인 시 같은 트랜잭션에서 코인 지급, 7일 연속 달성 보너스, 아이템 구매, 코인 거래 내역 |
| **꾸미기 (decor)** | 방·개인 방의 가구 배치 저장, 배치 가능한 아이템 목록, 방 썸네일(교체 시 이전 파일 자동 삭제) |
| **알림 (notification)** | 알림함, 안 읽은 개수, 읽음 처리, FCM 푸시(비동기 전송, 받는 사람 언어로 발송) |
| **신고·차단 (moderation)** | 사용자·콘텐츠 신고(운영자 메일 통보), 사용자 차단·해제, 차단한 사용자의 미션 지정 막기 |

## 🛠 기술 스택

| 구분 | 기술 |
|------|------|
| 언어 / 런타임 | ![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?style=flat-square&logo=kotlin&logoColor=white) ![Java](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white) |
| 프레임워크 | ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?style=flat-square&logo=springboot&logoColor=white) ![Spring Data JPA](https://img.shields.io/badge/Spring%20Data%20JPA-6DB33F?style=flat-square&logo=spring&logoColor=white) |
| 인증 | ![Spring Security](https://img.shields.io/badge/Spring%20Security-6DB33F?style=flat-square&logo=springsecurity&logoColor=white) ![JWT](https://img.shields.io/badge/JWT-000000?style=flat-square&logo=jsonwebtokens&logoColor=white) ![Google](https://img.shields.io/badge/Google%20Sign--In-4285F4?style=flat-square&logo=google&logoColor=white) ![Kakao](https://img.shields.io/badge/Kakao%20Login-FFCD00?style=flat-square&logo=kakao&logoColor=black) |
| 데이터베이스 | ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white) ![H2](https://img.shields.io/badge/H2-Test-lightgrey?style=flat-square) ![Flyway](https://img.shields.io/badge/Flyway-V1~V19-CC0200?style=flat-square&logo=flyway&logoColor=white) |
| 파일 저장소 | ![Amazon S3](https://img.shields.io/badge/Amazon%20S3-569A31?style=flat-square&logo=amazons3&logoColor=white) |
| 푸시 / 메일 | ![Firebase](https://img.shields.io/badge/FCM-FFCA28?style=flat-square&logo=firebase&logoColor=black) ![Gmail](https://img.shields.io/badge/Gmail%20SMTP-EA4335?style=flat-square&logo=gmail&logoColor=white) |
| API 문서 | ![Swagger](https://img.shields.io/badge/Swagger-85EA2D?style=flat-square&logo=swagger&logoColor=black) |
| 인프라 | ![AWS](https://img.shields.io/badge/AWS-EC2%20%7C%20ECR%20%7C%20S3%20%7C%20SSM-FF9900?style=flat-square&logo=amazonwebservices&logoColor=white) ![Caddy](https://img.shields.io/badge/Caddy-HTTPS-1F88C0?style=flat-square&logo=caddy&logoColor=white) |
| 테스트 | ![JUnit 5](https://img.shields.io/badge/JUnit%205-25A162?style=flat-square&logo=junit5&logoColor=white) |
| 빌드 / 배포 | ![Gradle](https://img.shields.io/badge/Gradle-02303A?style=flat-square&logo=gradle&logoColor=white) ![Docker](https://img.shields.io/badge/Docker-2496ED?style=flat-square&logo=docker&logoColor=white) ![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white) |

## 🏗 시스템 아키텍처

```mermaid
flowchart LR
    App["📱 Android 앱"] -->|HTTPS| Caddy

    subgraph EC2["AWS EC2 (Docker Compose)"]
        Caddy["Caddy<br/>HTTPS 인증서"] --> API["Spring Boot API"]
        API --> PG[("PostgreSQL 16")]
    end

    API -->|사진·영상| S3[("Amazon S3")]
    API -->|푸시 알림| FCM["Firebase Cloud Messaging"]
    API -->|비밀번호 재설정·신고 메일| SMTP["Gmail SMTP"]
    API -->|토큰 검증| OAuth["Google / Kakao"]

    GH["GitHub Actions"] -->|OIDC 로그인| ECR[("Amazon ECR")]
    GH -->|SSM 명령으로 갱신| EC2
    ECR -.이미지 pull.-> API
```

- `main`에 병합되면 GitHub Actions가 테스트를 돌린 뒤 이미지를 빌드해 ECR에 올리고, SSM으로 EC2의 컨테이너를 갱신합니다.
- AWS 권한은 OIDC로 받아서 GitHub에 저장된 비밀값이 없습니다.
- DB는 매일 `pg_dump`로 백업합니다 ([deploy/backup.sh](deploy/backup.sh)).

## 📁 프로젝트 구조

```
com.dq.backend
├── domain/                         # 비즈니스 도메인 (기능별 패키지)
│   ├── auth/                       # 회원가입, 로그인, 소셜 로그인(oauth), 토큰, 비밀번호 재설정
│   ├── user/                       # 내 정보, 아바타, 설정, 탈퇴
│   ├── room/                       # 방, 멤버, 초대 코드
│   ├── mission/                    # 미션, 미션 템플릿
│   ├── proof/                      # 인증 제출, 승인 투표, 반응, 피드
│   ├── reward/                     # 코인, 스트릭, 상점
│   ├── decor/                      # 방·개인 방 꾸미기
│   ├── notification/               # 알림함, FCM 푸시(push)
│   └── moderation/                 # 신고, 차단
└── global/                         # 공통 인프라
    ├── security/                   # JWT 발급·검증 필터, 현재 사용자 주입
    ├── config/                     # Security, OpenAPI, JPA, 스케줄링, 안내 페이지
    ├── error/                      # ErrorCode, BusinessException, GlobalExceptionHandler
    ├── storage/                    # 파일 저장 (S3 / 로컬)
    ├── ratelimit/                  # 로그인·회원가입·비밀번호 재설정 요청 횟수 제한
    ├── mail/                       # 메일 발송
    ├── i18n/                       # 한국어 / 영어 메시지
    ├── tx/                         # 트랜잭션 후처리
    ├── entity/                     # BaseTimeEntity (createdAt, updatedAt)
    ├── common/                     # PageResponse 공통 응답
    └── health/                     # 헬스체크 (DB 연결 포함)
```

각 도메인 내부는 `controller` · `service` · `entity` · `repository` · `dto` 계층으로 구성합니다.

## 🗂 ERD

```mermaid
erDiagram
    users ||--o{ refresh_tokens : ""
    users ||--o{ user_auth_providers : "소셜 계정"
    users ||--o{ password_reset_codes : ""
    users ||--o{ room_members : ""
    rooms ||--o{ room_members : ""
    users ||--o{ rooms : "방장"
    rooms ||--o{ missions : ""
    mission_templates ||--o{ missions : ""
    users ||--o{ missions : "생성 / 지정"
    missions ||--o{ proofs : ""
    users ||--o{ proofs : ""
    proofs ||--o{ proof_votes : ""
    proofs ||--o{ proof_reactions : ""
    proofs ||--o{ proof_views : ""
    users ||--o{ coin_transactions : ""
    items ||--o{ user_items : ""
    users ||--o{ user_items : ""
    rooms ||--o{ room_decorations : ""
    items ||--o{ room_decorations : ""
    users ||--|| user_rooms : "개인 방"
    users ||--o{ user_decorations : ""
    items ||--o{ user_decorations : ""
    users ||--o{ notifications : ""
    users ||--o{ user_blocks : "차단"
    users ||--o{ reports : "신고"
```

스키마는 Flyway 마이그레이션 [`db/migration`](src/main/resources/db/migration) (V1 ~ V19)으로 관리합니다.

## 📡 API 엔드포인트

전체 명세는 [docs/api.md](docs/api.md)에 있고, 로컬 실행 후 Swagger UI(`http://localhost:8080/swagger-ui.html`)로도 확인할 수 있습니다.

| 리소스 | Base Path | 주요 엔드포인트 |
|----------|-----------|----------------|
| 인증 | `/api/v1/auth` | 회원가입, 로그인, Google/Kakao 소셜 로그인, 토큰 재발급, 로그아웃, 비밀번호 재설정(요청·확인·변경) |
| 사용자 | `/api/v1/users` | 내 정보 조회·수정, 성별·언어 설정, 보유 아이템, 코인 내역, 비밀번호 변경, FCM 토큰, 회원 탈퇴, 다른 사용자 조회 |
| 방 | `/api/v1/rooms` | 공개 방 목록, 내 방 목록, 생성·수정·삭제, 초대 코드 참여, 나가기, 멤버 조회·내보내기, 방장 위임, 조회 기록 |
| 미션 | `/api/v1/rooms/{roomId}/missions`, `/api/v1/missions` | 방 미션 목록, 오늘의 미션, 생성·수정·삭제, 내 미션 |
| 인증 제출 | `/api/v1/missions/{missionId}/proofs`, `/api/v1/proofs` | 인증 업로드, 조회·삭제, 승인·거절, 반응, 방 피드, 승인 대기 목록 |
| 상점 | `/api/v1/shop/items` | 아이템 목록·상세, 구매 |
| 꾸미기 | `/api/v1/rooms/{roomId}/decorations`, `/api/v1/users/me/decorations` | 방·개인 방 배치 조회·저장, 배치 가능한 아이템 |
| 알림 | `/api/v1/notifications` | 알림 목록, 안 읽은 개수, 읽음 처리, 모두 읽음 |
| 신고·차단 | `/api/v1/reports`, `/api/v1/users/me/blocks` | 신고, 차단 목록·차단·해제 |
| 헬스체크 | `/api/v1/health` | 서버·DB 상태 |
| 안내 페이지 | `/privacy`, `/terms`, `/account-deletion` (`/en/...`) | 개인정보처리방침, 이용약관, 계정 삭제 안내 (Play 스토어 등록용) |

## 🚀 로컬 실행

```bash
# 1. 로컬 PostgreSQL (Docker, 포트 5433)
docker compose up -d

# 2. 서버 실행 (기본 프로필 local). 기동 시 Flyway가 마이그레이션을 적용합니다.
./gradlew bootRun

# 3. 확인
curl http://localhost:8080/api/v1/health
```

| 환경변수 | 용도 | 없을 때 |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | DB 접속 | 로컬 Docker DB |
| `JWT_SECRET` | 토큰 서명 키 | 로컬 전용 기본값 (운영은 필수) |
| `UPLOAD_TYPE` | `s3` 또는 `local` | `local` (`./uploads`) |
| `FCM_CREDENTIALS_PATH` | Firebase 서비스 계정 JSON 경로 | 푸시를 로그로만 출력 |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | Gmail 주소·앱 비밀번호 | 메일을 로그로만 출력 |
| `SWAGGER_ENABLED` | 운영에서 Swagger 켜기 | 운영은 꺼짐 |

## 🧪 테스트

```bash
./gradlew test
```

- JUnit 5 테스트 120개. H2 인메모리 DB를 써서 Postgres 없이 돌아갑니다.
- `PostgresMigrationTest`는 실제 PostgreSQL에 V1~V19 마이그레이션을 적용해 엔티티와 스키마가 맞는지 검사합니다. `DQ_TEST_PG_URL`이 있을 때만 실행되며, CI에서는 PostgreSQL 서비스 컨테이너를 띄워 항상 돌립니다. 배포는 이 테스트가 모두 통과해야 진행됩니다.

## 🌿 브랜치 전략

GitHub Flow를 따릅니다. `main`은 항상 배포 가능한 상태를 유지하며, 컴포넌트 단위로 브랜치를 만들어 PR로 병합합니다.

| 브랜치 | 용도 |
|---|---|
| `main` | 배포되는 안정 버전 (병합 시 자동 배포) |
| `feat/*` | 새로운 기능 개발 (예: `feat/auth`, `feat/room`, `feat/proof`) |
| `fix/*` | 버그 수정 |
| `chore/*` | 설정, 빌드, 인프라 |
| `docs/*` | 문서 |
| `ci/*` | CI/CD 워크플로 |

### 작업 흐름

1. `main`에서 브랜치 생성
2. 작업 후 커밋 & 푸시
3. `main`으로 PR 생성
4. CI 통과 후 병합 → 자동 배포
5. 병합된 브랜치는 삭제

## 📝 커밋 컨벤션

`타입: 작업 내용`

| 타입 | 설명 |
|---|---|
| `feat` | 새로운 기능 추가 |
| `fix` | 버그 수정 |
| `refactor` | 기능 변경 없는 코드 개선 |
| `chore` | 프로젝트 설정, 빌드, 인프라 |
| `docs` | 문서 작성 및 수정 |
| `test` | 테스트 코드 작성 |
