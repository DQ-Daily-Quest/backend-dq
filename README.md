# Daily Quest — Backend

Daily Quest 앱의 백엔드 서버입니다. (Team JJJ · 담당: 임정원)

- 언어/프레임워크: Kotlin 2.3, Spring Boot 4.1 (Java 17)
- DB: PostgreSQL 16
- API 명세: [docs/api.md](docs/api.md) · 실행 후 Swagger UI: http://localhost:8080/swagger-ui.html

## 실행 방법

```bash
# 1. 로컬 PostgreSQL (Docker, 포트 5433)
docker compose up -d

# 2. 서버 실행 (기본 프로필 local) — 기동 시 Flyway가 db/migration 의 SQL을 순서대로 적용
./gradlew bootRun

# 3. 확인
curl http://localhost:8080/api/v1/health
```

테스트: `./gradlew test` (H2 인메모리 DB 사용, Postgres 불필요)

## DB 스키마 관리 (Flyway)

- 스키마는 `src/main/resources/db/migration/V{n}__{설명}.sql` 로 관리합니다. Hibernate는 `ddl-auto=validate` 로 엔티티와 DB가 맞는지 검증만 합니다.
- 새 테이블/컬럼이 필요하면 **기존 파일을 고치지 말고** 다음 번호의 새 파일을 추가합니다. (예: `V2__rooms.sql`)
- 이전에 `ddl-auto=update` 로 만든 로컬 DB가 있으면 한 번 초기화합니다: `docker compose down -v && docker compose up -d`
- 테스트(H2)는 Flyway 를 끄고 Hibernate 자동 생성을 씁니다. (Flyway SQL 은 PostgreSQL 전용)

DB 접속 정보는 `application.yml`의 환경변수로 바꿀 수 있습니다: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `UPLOAD_DIR`.
푸시 알림은 `FCM_CREDENTIALS_PATH`(Firebase 서비스 계정 JSON 경로)를 주면 FCM 으로, 없으면 로그로만 나갑니다.
메일(비밀번호 재설정 코드)은 `MAIL_USERNAME`·`MAIL_PASSWORD`(Gmail 주소·앱 비밀번호)를 주면 SMTP 로, 없으면 로컬에서는 로그로만 나갑니다(코드는 DEBUG 로그).

## 배포

- 운영은 `prod` 프로필 + Docker 이미지로 띄웁니다. 비밀값(`JWT_SECRET`, DB 접속 정보)은 환경변수로만 받고 기본값이 없습니다.
- 업로드 파일은 `UPLOAD_TYPE=s3` 로 S3 에 저장합니다 (로컬 개발은 `local`, `./uploads`).
- 운영 Swagger 는 기본 꺼져 있고 `SWAGGER_ENABLED=true` 로만 켭니다.
- 이미지 빌드: `docker build -t backend-dq .` · 서버 구성 파일: [deploy/](deploy/) · 절차: [docs/deploy.md](docs/deploy.md)
- `main` 에 병합되면 GitHub Actions 가 OIDC 로 AWS 역할을 맡아 이미지를 ECR(비공개)에 올리고 SSM 으로 EC2 를 갱신합니다 (`.github/workflows/deploy.yml`). GitHub 에 저장되는 비밀값은 없습니다.

## 패키지 구조

```
com.dq.backend
├── global            # 도메인과 무관한 공통 코드
│   ├── common        # PageResponse 등 공통 응답
│   ├── config        # Security, OpenAPI, JPA 설정
│   ├── entity        # BaseTimeEntity (createdAt/updatedAt)
│   ├── error         # ErrorCode, BusinessException, GlobalExceptionHandler
│   └── health        # 헬스체크
└── domain            # 기능별 패키지 (api.md 장 순서)
    ├── auth          # 2장 인증
    ├── user          # 3장 사용자
    ├── room          # 4장 룸
    ├── mission       # 5장 미션
    ├── proof         # 6장 인증 제출
    ├── reward        # 7장 보상·상점
    ├── decor         # 8장 데코
    └── notification  # 9장 알림 (알림함 + FCM 푸시, 자격 증명 없으면 로그 전용)
```

각 도메인 패키지는 `controller / service / repository / entity / dto` 로 나눕니다.

## 공통 규칙 (api.md 1장)

- 성공 응답은 데이터를 그대로 반환, 목록은 `PageResponse`
- 에러 응답은 `{ code, message, timestamp }` — `BusinessException(ErrorCode)`를 던지면 자동 변환
- 인증이 필요한 경로는 `Authorization: Bearer {accessToken}` (JWT 필터는 `feat/auth`에서 추가)

## 브랜치 전략

- `main`: 항상 실행 가능한 상태 유지
- 컴포넌트 단위로 브랜치를 따서 작업 후 PR로 `main`에 병합
  - 예: `docs/api-spec`, `chore/project-setup`, `feat/auth`, `feat/room`, `feat/mission`, `feat/proof`, `feat/reward`, `feat/decor`
- 커밋 메시지: `type: 내용` (`feat`, `fix`, `docs`, `chore`, `refactor`, `test`)
