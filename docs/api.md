# Daily Quest API 명세서

> 버전: v0.24 · 작성일: 2026-11-05 · 최종 수정: 2026-12-03 · 담당: 백엔드(임정원)
>
> 기획 원본은 Manyfast 프로젝트 "Daily Quest (DQ)"의 기능명세서입니다. 이 문서는 그 결정을 API 계약으로 옮긴 것이며, 기획에서 아직 **미결정**인 수치는 12장에 모아 두고 본문에는 권장 기본값을 적었습니다 (표시: †).
>
> 코드가 올라간 뒤에는 Swagger UI(`/swagger-ui.html`)가 기준이 되고, 이 문서는 설계 의도와 흐름 설명 위주로 유지합니다.

## 목차

1. [공통 규칙](#1-공통-규칙)
2. [인증 (Auth)](#2-인증-auth)
3. [사용자 (User)](#3-사용자-user)
4. [룸 (Room)](#4-룸-room)
5. [미션 (Mission)](#5-미션-mission)
6. [인증 제출 (Proof)](#6-인증-제출-proof)
7. [보상 · 상점 (Reward / Shop)](#7-보상--상점-reward--shop)
8. [데코 (Decor)](#8-데코-decor)
9. [알림 (Notification)](#9-알림-notification)
10. [도메인 모델 요약](#10-도메인-모델-요약)
11. [MVP 우선순위](#11-mvp-우선순위)
12. [미결정 사항](#12-미결정-사항)
13. [신고 · 차단 (Moderation)](#13-신고--차단-moderation)

---

## 1. 공통 규칙

### 1.1 기본 정보

| 항목 | 값 |
|---|---|
| Base URL (로컬) | `http://localhost:8080/api/v1` |
| 프로토콜 | HTTPS (배포), HTTP (로컬) |
| 데이터 형식 | `application/json; charset=utf-8` (파일 업로드만 `multipart/form-data`) |
| 날짜/시간 | ISO 8601, UTC. 예: `2026-11-05T09:30:00Z` |
| 날짜(일 단위) | `YYYY-MM-DD`, 서버 기준 KST(Asia/Seoul)로 "오늘" 판정 |
| ID | 숫자 `Long` |

### 1.2 인증 방식

- 로그인 성공 시 **JWT Access Token**(유효 30분)과 **Refresh Token**(유효 7일)을 발급합니다.
- Access Token 만료 시 `TOKEN_EXPIRED`(401)를 받으면 2.3으로 재발급합니다. 토큰이 없거나 위조됐으면 `UNAUTHORIZED`(401).
- 인증이 필요한 요청은 헤더에 토큰을 넣습니다.

```
Authorization: Bearer {accessToken}
```

- 아래 표에서 🔒 표시가 있는 API는 인증 필수입니다.

### 1.3 응답 형식

성공 응답은 데이터를 **그대로** 반환합니다. (별도 래퍼 없음)

```json
{ "id": 1, "name": "JJJ Room" }
```

목록 응답은 페이지 정보를 포함합니다.

```json
{
  "content": [ { "id": 1, "name": "JJJ Room" } ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3
}
```

에러 응답은 항상 아래 형식입니다.

```json
{
  "code": "ROOM_NOT_FOUND",
  "message": "존재하지 않는 룸입니다.",
  "timestamp": "2026-11-05T09:30:00Z"
}
```

### 1.4 HTTP 상태 코드

| 코드 | 의미 |
|---|---|
| 200 | 성공 |
| 201 | 생성 성공 |
| 204 | 성공, 응답 본문 없음 (삭제 등) |
| 400 | 요청 값 오류 (유효성 검증 실패) |
| 401 | 토큰 없음 / 만료 / 위조 |
| 403 | 권한 없음 (예: 룸 멤버가 아님) |
| 404 | 리소스 없음 |
| 409 | 충돌 (중복 이메일, 이미 가입된 룸, 중복 제출 등) |
| 500 | 서버 오류 |

### 1.5 공통 에러 코드

| code | HTTP | 설명 |
|---|---|---|
| `VALIDATION_ERROR` | 400 | 필수 값 누락, 형식 오류 |
| `UNAUTHORIZED` | 401 | 인증 실패 |
| `TOKEN_EXPIRED` | 401 | Access Token 만료 → refresh 필요 |
| `FORBIDDEN` | 403 | 권한 없음 |
| `NOT_FOUND` | 404 | 리소스 없음 (세부 코드는 각 섹션 참고) |
| `METHOD_NOT_ALLOWED` | 405 | 경로는 맞지만 HTTP 메서드가 다름 |
| `CONFLICT` | 409 | 동시에 들어온 요청과 겹침(같은 닉네임 동시 가입, 리액션 연속 탭 등). 다시 조회하거나 재시도 |
| `UNSUPPORTED_CONTENT_TYPE` | 415 | `Content-Type` 이 다름 (JSON 요청은 `application/json`, 업로드는 `multipart/form-data`) |
| `TOO_MANY_REQUESTS` | 429 | 요청 횟수 제한(1.7). `Retry-After` 헤더 참고 |
| `INTERNAL_ERROR` | 500 | 서버 오류 |

### 1.6 페이지네이션 쿼리

목록 API 공통 쿼리 파라미터입니다.

| 파라미터 | 기본값 | 설명 |
|---|---|---|
| `page` | 0 | 0부터 시작 |
| `size` | 20 | 최대 100 |
| `sort` | API별 상이 | 예: `createdAt,desc` |

---

### 1.7 요청 횟수 제한 (v0.11)

한도를 넘으면 `429 TOO_MANY_REQUESTS` 와 `Retry-After: <초>` 헤더를 돌려줍니다. 앱은 "잠시 후 다시 시도해 주세요"를 보여 주고 자동 재시도는 하지 마세요.

| 대상 | 한도 (IP당) |
|---|---|
| `POST /auth/login`, `POST /auth/oauth/{provider}` | 1분에 120번 |
| `POST /auth/refresh` | 1분에 300번 |
| `POST /auth/signup` | 10분에 300번 |
| `POST /auth/password-reset/*` | 10분에 120번 |
| `POST /uploads` | 1분에 120번 |
| `POST /reports` | 10분에 60번 |

- 한도는 스크립트로 쏟아붓는 요청을 막기 위한 값이라 정상적인 사용에서는 닿지 않습니다. 같은 와이파이를 쓰는 여러 사용자는 한도를 함께 씁니다.
- **로그인 실패**는 계정별로 따로 셉니다: 같은 이메일로 **10분 안에 10번 틀리면** 그 이메일의 로그인이 남은 시간 동안 429 입니다(맞는 비밀번호여도). 로그인에 성공하면 횟수가 지워집니다.

### 1.8 언어 (v0.22)

앱은 모든 요청에 `Accept-Language: ko` 또는 `en` 을 보냅니다. 서버는 `ko`·`en` 만 알아듣고, 그 밖의 값이나 헤더가 없으면 `ko` 입니다. `en-US,en;q=0.9` 처럼 지역이 붙어도 `en` 으로 봅니다.

`en` 일 때 영어로 바뀌는 것:

| 대상 | 필드 |
|---|---|
| 상품 이름 (상점, 인벤토리, 아바타 착용 정보, 꾸미기의 아이템) | `name` |
| 오늘의 미션 (APP 미션) 내용 (미션 목록·상세, 룸 상세의 `todayMission`, 피드·인증의 미션 요약) | `content` |

- 영어 문구가 없으면 한국어가 그대로 옵니다.
- 사람이 쓴 글(멤버가 보낸 미션, 닉네임, 룸 이름, 인증 글)은 번역하지 않습니다.
- 알림 제목·본문은 요청 헤더가 아니라 받는 사람이 3.8로 저장한 언어를 따릅니다(v0.23). 비밀번호 재설정 메일은 2.6을 따르고(v0.24), 오류 `message` 는 한국어입니다. 오류는 `code` 를 보고 앱이 문구를 정합니다.

---

## 2. 인증 (Auth)

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| POST | `/auth/signup` | 회원가입 | |
| POST | `/auth/login` | 로그인 | |
| POST | `/auth/refresh` | 토큰 재발급 | |
| POST | `/auth/logout` | 로그아웃 (Refresh Token 폐기, 푸시 토큰 해제) | 🔒 |
| POST | `/auth/oauth/{provider}` | 소셜 로그인 (google \| kakao) | |
| POST | `/auth/password-reset/request` | 비밀번호 재설정 인증 코드 메일 요청 | |
| POST | `/auth/password-reset/verify` | 인증 코드 확인 | |
| POST | `/auth/password-reset/confirm` | 인증 코드로 새 비밀번호 설정 | |

### 2.1 회원가입 `POST /auth/signup`

요청

```json
{
  "email": "jeongwon@example.com",
  "password": "P@ssw0rd!",
  "nickname": "정원",
  "gender": "FEMALE"
}
```

| 필드 | 타입 | 필수 | 제약 |
|---|---|---|---|
| email | string | O | 이메일 형식, 유일. **대소문자와 앞뒤 공백은 구분하지 않고 소문자로 저장**합니다(로그인·비밀번호 찾기도 같음) |
| password | string | O | 8~64자, UTF-8 72바이트 이하(영문·숫자는 64자, 한글은 24자까지) |
| nickname | string | O | 2~12자, 유일. 앞뒤 공백은 제거합니다. `탈퇴회원`으로 시작할 수 없습니다 |
| gender | string | 권장 | `MALE` \| `FEMALE`. 아바타 체형이며 **한 번 정하면 바꿀 수 없습니다.** 보내면 그 체형의 기본 한 벌이 바로 지급됩니다. 생략하면 `null`로 가입되고 3.7로 한 번 정해야 합니다. |

응답 `201`

```json
{
  "userId": 1,
  "email": "jeongwon@example.com",
  "nickname": "정원",
  "gender": "FEMALE"
}
```

에러: `DUPLICATE_EMAIL` (409), `DUPLICATE_NICKNAME` (409), `VALIDATION_ERROR` (400)

### 2.2 로그인 `POST /auth/login`

요청

```json
{ "email": "jeongwon@example.com", "password": "P@ssw0rd!" }
```

응답 `200`

```json
{
  "accessToken": "eyJhbGciOi...",
  "refreshToken": "eyJhbGciOi...",
  "expiresIn": 1800,
  "user": { "userId": 1, "nickname": "정원", "avatarUrl": null, "coins": 0, "gender": "FEMALE" }
}
```

`user.gender`가 `null`이면 아직 성별을 정하지 않은 계정입니다(소셜 가입 직후 등). 앱은 홈으로 가기 전에 성별 선택 화면을 띄우고 3.7을 호출합니다. 소셜 로그인(2.5)과 토큰 재발급(2.3) 응답도 같습니다.

에러: `INVALID_CREDENTIALS` (401)

공개 경로(가입, 로그인, 토큰 재발급, 소셜 로그인, 비밀번호 찾기)는 `Authorization` 헤더를 보지 않습니다. 만료된 토큰이 붙어 있어도 정상 처리됩니다(v0.10).

### 2.3 토큰 재발급 `POST /auth/refresh`

요청

```json
{ "refreshToken": "eyJhbGciOi..." }
```

응답 `200`: 2.2와 동일한 토큰 구조 (Refresh Token도 새로 발급, 기존 것은 폐기 — 회전)

에러: `INVALID_REFRESH_TOKEN` (401)

### 2.4 로그아웃 `POST /auth/logout` 🔒

요청 본문 없음. 서버에 저장된 이 사용자의 Refresh Token을 모두 폐기합니다 (모든 기기 로그아웃). Access Token은 만료 시각까지 유효합니다.

이 계정의 **푸시 토큰도 함께 해제**합니다(v0.8). 로그아웃한 기기로 이 계정의 푸시가 더 가지 않습니다. 알림은 알림함에 계속 쌓이며, 다시 로그인한 뒤 3.4로 토큰을 등록하면 푸시가 재개됩니다. **Access Token이 만료된 상태에서는 401이 나므로, 로그아웃 전에 토큰을 갱신하거나 만료 전에 호출하세요.**

응답 `204`

### 2.5 소셜 로그인 `POST /auth/oauth/{provider}`

`provider` = `google` | `kakao`. 앱이 각 SDK로 받은 **ID 토큰**을 보내면 서버가 검증한 뒤 연결된 계정으로 로그인하거나 새 계정을 만들고, 2.2와 같은 자체 JWT를 발급합니다. 이후 API는 이메일 로그인과 동일합니다.

```json
{ "idToken": "eyJhbGciOi..." }
```

응답 `200`: 2.2 토큰 구조 + `isNewUser`(이번 호출로 계정이 생성됐는지)

검증 규칙
- Google: JWKS 서명, `iss` = accounts.google.com, `aud` = 서버용 웹 클라이언트 ID. 프로필: `sub`, `name`, `email`(검증된 경우), `picture`.
- Kakao(OpenID Connect): JWKS 서명, `iss` = https://kauth.kakao.com, `aud` = REST API 키 또는 네이티브 앱 키. 프로필: `sub`, `nickname`, `picture`. 이메일은 비즈 앱 전환 전이라 받지 않음.
- 계정 생성 시 닉네임은 제공자 닉네임을 2~12자로 다듬고 중복이면 숫자 접미사. 이메일이 이미 다른 계정에 있으면 비워 둠(자동 병합 안 함 †). 기본 아이템 자동 지급.
- 소셜 전용 계정은 `password_hash`가 없어 이메일 로그인·비밀번호 변경이 불가(`NO_PASSWORD_SET`, 409). 탈퇴는 비밀번호 없이 가능.
- 연결 정보는 `user_auth_providers (provider, provider_user_id)`에 저장. 탈퇴 시 연결이 삭제되어 같은 소셜 계정으로 다시 로그인하면 새 계정이 만들어집니다.

에러: `INVALID_OAUTH_TOKEN` (401), `VALIDATION_ERROR` (400, 지원하지 않는 provider)

### 2.6 비밀번호 재설정 코드 요청 `POST /auth/password-reset/request`

로그인 화면의 "비밀번호 찾기". 가입한 이메일로 **6자리 숫자 인증 코드**를 보냅니다. 로그인 없이 호출합니다.

```json
{ "email": "user@example.com" }
```

응답 `204` (본문 없음)

- **가입 여부와 상관없이 항상 204** 입니다. 가입되지 않은 이메일, 소셜 전용 계정(비밀번호 없음), 탈퇴 계정에는 메일을 보내지 않지만 응답은 같습니다(가입 여부 노출 방지). 화면 문구는 "가입된 이메일이라면 인증 코드를 보냈어요" 를 권장합니다.
- 코드는 **10분** 유효합니다. 새로 요청하면 이전 코드는 무효가 됩니다.
- 같은 계정의 **1분 이내 재요청은 무시**됩니다(응답은 204, 메일은 안 감). "다시 보내기" 버튼은 60초 뒤에 켜 주세요.
- 메일은 응답 뒤에 따로 발송되어 도착까지 몇 초 걸릴 수 있습니다. 스팸함 안내를 권장합니다.
- 메일 언어(v0.24): 요청의 `Accept-Language` 가 `en` 이거나 그 계정의 저장된 언어(3.8)가 `en` 이면 영어 메일, 아니면 한국어 메일입니다.

에러: `VALIDATION_ERROR` (400, 이메일 형식), `MAIL_UNAVAILABLE` (503, 서버 메일 계정 미설정)

### 2.7 인증 코드 확인 `POST /auth/password-reset/verify`

새 비밀번호 입력 화면으로 넘어가기 전에 코드가 맞는지만 확인합니다. 코드는 소모되지 않습니다. 코드와 새 비밀번호를 한 화면에서 받는다면 건너뛰고 2.8만 호출해도 됩니다.

```json
{ "email": "user@example.com", "code": "482913" }
```

응답 `204`

에러: `INVALID_RESET_CODE` (400). 코드 불일치, 만료, 요청한 적 없음, 가입되지 않은 이메일을 구분하지 않습니다. **5번 틀리면 코드가 잠겨** 맞는 코드도 통하지 않습니다(2.7과 2.8의 실패를 합산). 잠긴 뒤에는 **코드를 보낸 시각부터 15분이 지나야** 2.6으로 새 코드를 받을 수 있습니다. 그 전의 2.6 요청은 204를 돌려주지만 메일은 가지 않습니다(v0.9). 계정별로 **한 시간에 코드는 5개, 틀린 입력은 10번**까지이며 넘으면 같은 방식으로 조용히 막힙니다(v0.12). 재설정에 성공하면 로그인 실패 잠금(1.7)도 풀립니다.

### 2.8 새 비밀번호 설정 `POST /auth/password-reset/confirm`

```json
{ "email": "user@example.com", "code": "482913", "newPassword": "N3wP@ssword" }
```

응답 `204`

- `newPassword` 는 가입과 같은 규칙(8~64자)입니다.
- 성공하면 코드는 폐기되고, 이 계정의 **Refresh Token 이 모두 폐기**됩니다(모든 기기 로그아웃). 자동 로그인되지 않으니 로그인 화면으로 보내 새 비밀번호로 로그인하게 합니다.

에러: `INVALID_RESET_CODE` (400, 2.7과 동일), `VALIDATION_ERROR` (400, 비밀번호 길이)

---

## 3. 사용자 (User)

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/users/me` | 내 정보 | 🔒 |
| PATCH | `/users/me` | 내 정보 수정 (닉네임, 아바타 구성) | 🔒 |
| GET | `/users/{userId}` | 다른 사용자 공개 프로필 | 🔒 |
| PUT | `/users/me/fcm-token` | 푸시 알림 토큰 등록 | 🔒 |
| DELETE | `/users/me/fcm-token` | 푸시 알림 토큰 해제 | 🔒 |
| PATCH | `/users/me/password` | 비밀번호 변경 | 🔒 |
| DELETE | `/users/me` | 회원 탈퇴 | 🔒 |
| PUT | `/users/me/gender` | 성별(아바타 체형) 확정, 1회만 | 🔒 |
| PUT | `/users/me/language` | 앱 언어 저장 (푸시·알림 글 언어) | 🔒 |

### 3.1 내 정보 `GET /users/me` 🔒

응답 `200`

```json
{
  "userId": 1,
  "email": "jeongwon@example.com",
  "nickname": "정원",
  "hasPassword": true,
  "gender": "FEMALE",
  "coins": 350,
  "avatar": {
    "hair": 12,
    "eyes": 31,
    "skin": 40,
    "top": 5,
    "bottom": 3,
    "shoes": 8,
    "hat": null
  },
  "streak": { "current": 3, "longest": 5 },
  "stats": {
    "roomCount": 2,
    "completedMissionCount": 17
  },
  "createdAt": "2026-11-05T09:30:00Z",
  "language": "ko"
}
```

- `language` (v0.23): 서버에 저장된 앱 언어(`ko` | `en`). 3.8로 바꿉니다. 처음에는 `ko`.

`avatar`의 슬롯은 7개(`hair`, `eyes`, `skin`, `top`, `bottom`, `shoes`, `hat`)이며 각 값은 보유한 아이템(`items.id`)의 ID입니다. 착용 안 함은 `null`. 가입 시 기본 아이템(`isDefault`)이 자동 지급되어 착용됩니다.
`hasPassword`: 비밀번호가 설정된 계정이면 `true`. 소셜 전용 계정(Google·Kakao로만 가입)은 `false`이므로 비밀번호 변경 메뉴를 숨기고, 탈퇴 시 비밀번호 입력도 생략합니다. `PATCH /users/me` 응답에도 같은 필드가 들어갑니다.
`gender`: 아바타 체형 `MALE` | `FEMALE`. `null`이면 아직 선택 전이므로 3.7로 정해야 아바타가 생깁니다(그 전에는 `avatar`의 모든 슬롯이 `null`).
`streak`: 연속 달성 일수. 하루에 APPROVED 인증이 1건 이상 있으면 그날이 달성으로 집계됩니다 (7장 보상 규칙 참고).

### 3.2 내 정보 수정 `PATCH /users/me` 🔒

보내는 필드만 수정됩니다.

```json
{
  "nickname": "정원이",
  "avatar": { "hair": 12, "top": 7, "shoes": 9, "hat": 21 }
}
```

`avatar`는 보내는 슬롯만 바꿉니다. 슬롯을 `null`로 보내면 해제합니다.

에러: `DUPLICATE_NICKNAME` (409), `ITEM_NOT_OWNED` (403, 보유하지 않은 아이템 착용 시), `ITEM_GENDER_MISMATCH` (409, 내 체형용이 아닌 아이템)

### 3.3 공개 프로필 `GET /users/{userId}` 🔒

응답 `200`: `userId`, `nickname`, `gender`, `avatar`, `stats`, `roomThumbnailUrl` 만 반환 (이메일, 코인 제외). `roomThumbnailUrl`(v0.19)은 그 사람의 개인 방 사진(8.5)이고, 없으면 기본 빈 방 그림(4.1, v0.20)입니다. 다른 사용자의 아바타를 그릴 때는 `avatar`의 아이템 ID들을 7.1.1로 한 번에 조회해 `modelUrl`을 얻습니다.

에러: `USER_NOT_FOUND` (404)

### 3.4 FCM 토큰 등록 `PUT /users/me/fcm-token` 🔒

```json
{ "token": "fcm-device-token..." }
```

응답 `204`

- **기기 토큰은 한 계정에만 연결됩니다**(v0.8). 같은 토큰이 다른 계정에 등록돼 있으면 그 계정에서 자동으로 해제됩니다. 한 기기에서 계정을 바꿔 로그인해도 이전 계정의 푸시가 오지 않습니다.
- 로그인 직후와 토큰이 바뀔 때마다 호출하세요.

`DELETE /users/me/fcm-token` (v0.8): 이 계정의 푸시 토큰을 해제합니다. 본문 없음, 응답 `204`. 토큰이 없어도 204입니다. 로그아웃(2.4), 비밀번호 재설정 완료(2.8), 탈퇴(3.6) 때는 서버가 알아서 해제하므로 따로 부를 필요가 없습니다.

### 3.5 비밀번호 변경 `PATCH /users/me/password` 🔒

```json
{ "currentPassword": "P@ssw0rd!", "newPassword": "N3wP@ss!" }
```

| 필드 | 타입 | 필수 | 제약 |
|---|---|---|---|
| currentPassword | string | O | |
| newPassword | string | O | 8~64자, 현재 비밀번호와 달라야 함 |

응답 `204`. 변경 후 이 사용자의 Refresh Token을 모두 폐기합니다 (다른 기기 재로그인 유도).

에러: `INVALID_CREDENTIALS` (401, 현재 비밀번호 불일치), `VALIDATION_ERROR` (400)

### 3.6 회원 탈퇴 `DELETE /users/me` 🔒

```json
{ "password": "P@ssw0rd!" }
```

- 본인 확인을 위해 비밀번호를 받습니다. 불일치 시 `INVALID_CREDENTIALS` (401).
- **방장인 룸이 하나라도 있으면 탈퇴할 수 없습니다** (`OWNER_MUST_TRANSFER`, 409). 4.13으로 위임하거나 4.6으로 삭제한 뒤 탈퇴합니다.
- 탈퇴 시 계정 로그인 정보는 삭제하고, 보상 등 나머지 활동 기록은 **익명화해 보존**합니다 (`users` 행은 남기되 `email`·`password_hash`·`fcm_token`·`gender`를 비우고 `nickname`을 `탈퇴회원…`으로 바꿈, `deleted_at` 기록). 룸 멤버십과 Refresh Token은 삭제합니다. 개인 방(8.4)의 배치와 방 사진도 삭제합니다(v0.19).
- **올린 인증은 상태와 관계없이 모두 삭제됩니다(v0.21).** 사진·영상·썸네일 파일, 그 인증에 달린 투표·리액션·조회 기록·알림도 함께 지워집니다. 다른 멤버의 피드에서 사라지고 `GET /proofs/{id}` 는 `PROOF_NOT_FOUND` 가 됩니다. 받은 알림과 차단 목록도 지워집니다.
- 남는 것: 만든 미션(작성자는 탈퇴회원으로 표시), 다른 사람의 인증에 남긴 투표·리액션, 코인·아이템·아바타·연속 달성 기록(익명 계정에 연결), 접수한 신고.

응답 `204`

### 3.7 성별(아바타 체형) 확정 `PUT /users/me/gender` 🔒

```json
{ "gender": "MALE" }
```

- 값은 `MALE` | `FEMALE`. 에셋 폴더 기준으로 `MALE` = boy, `FEMALE` = girl 입니다.
- **계정당 한 번만** 가능합니다. 이미 정해진 계정이 다시 호출하면 같은 값이어도 `GENDER_ALREADY_SET` (409).
- 확정하는 순간 그 체형의 **기본 한 벌**(피부 3종, 눈, 머리, 상의, 하의, 신발, 모자)이 지급되고, 모자를 뺀 슬롯에 자동 착용됩니다. 피부는 첫 번째 톤이 착용되며 나머지 2종은 보유 상태라 3.2로 바꿔 입을 수 있습니다.
- 대상: 소셜 로그인으로 가입한 계정, `gender` 없이 가입한 계정, 이 기능 이전에 가입한 기존 계정.

응답 `200`: 3.1과 같은 내 정보 (`gender`와 `avatar`가 채워진 상태)

에러: `GENDER_ALREADY_SET` (409), `VALIDATION_ERROR` (400, 값이 없거나 잘못됨)

### 3.8 앱 언어 저장 `PUT /users/me/language` 🔒 (v0.23)

```json
{ "language": "en" }
```

- 값은 `ko` | `en`. 그 밖의 값은 `VALIDATION_ERROR` (400).
- 푸시와 알림 목록(9장)의 제목·본문은 **알림이 만들어질 때 받는 사람의 이 언어로** 저장·발송됩니다. 다른 사람의 행동으로 생기는 알림이라 요청 헤더(1.8)로는 알 수 없어서 따로 저장합니다.
- 앱은 로그인 직후와 언어를 바꿀 때 호출합니다. 언어를 바꿔도 이미 받은 알림의 글은 그대로입니다.

응답 `204`

---

## 4. 룸 (Room)

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/rooms` | 공개 룸 목록 (홈 Public 탭) | 🔒 |
| GET | `/rooms/mine` | 내가 속한 룸 목록 (홈 Private 탭) | 🔒 |
| POST | `/rooms` | 룸 생성 | 🔒 |
| GET | `/rooms/{roomId}` | 룸 상세 | 🔒 |
| PATCH | `/rooms/{roomId}` | 룸 수정 (방장) | 🔒 |
| DELETE | `/rooms/{roomId}` | 룸 삭제 (방장) | 🔒 |
| POST | `/rooms/{roomId}/join` | 공개 룸 참여 | 🔒 |
| POST | `/rooms/join` | 초대코드로 비공개 룸 참여 | 🔒 |
| DELETE | `/rooms/{roomId}/leave` | 룸 나가기 | 🔒 |
| GET | `/rooms/{roomId}/members` | 멤버 목록 (아바타 포함) | 🔒 |
| POST | `/rooms/{roomId}/invite-code` | 초대코드 재발급 (방장) | 🔒 |
| DELETE | `/rooms/{roomId}/members/{userId}` | 멤버 내보내기 (방장) | 🔒 |
| POST | `/rooms/{roomId}/transfer-owner` | 방장 위임 (방장) | 🔒 |
| POST | `/rooms/{roomId}/view` | 조회 기록 (조회수 +1) | 🔒 |

### 4.1 공개 룸 목록 `GET /rooms` 🔒

쿼리: 페이지네이션 + `keyword`(이름 검색, 선택), `sort` 기본 `popularity,desc`(조회수순). 그 외 `createdAt,desc`(최신순) 허용

응답 `200`

```json
{
  "content": [
    {
      "roomId": 3,
      "name": "Study Crew",
      "description": "매일 공부 인증",
      "isPublic": true,
      "memberCount": 6,
      "maxMembers": 10,
      "thumbnailUrl": null,
      "viewCount": 128,
      "isHot": true,
      "joined": false
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`joined`: 요청자가 이미 멤버인지.

`thumbnailUrl`(v0.17): 룸 대표 사진. 멤버가 꾸미기를 저장할 때 함께 보낸 방 캡처입니다(8.2).

**기본 빈 방 그림(v0.20)**: 사진이 없는 방은 `null` 대신 기본 빈 방 그림의 주소가 옵니다. 그래서 `thumbnailUrl` 은 항상 값이 있고, 앱은 그대로 표시하면 됩니다.

- 주소: `https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/rooms/default/room_empty_v1.png` (640×480, 4:3, 배경 투명). 모든 방이 같은 주소를 받으니 한 번만 내려받으면 됩니다.
- 적용되는 곳: 4.1·4.2 목록, 4.4 상세, 8.1·8.4·8.7 꾸미기 조회의 `thumbnailUrl`, 3.3 공개 프로필의 `roomThumbnailUrl`.
- 실제 사진이 있는지 가려야 하면 주소에 `/rooms/default/` 가 들어 있는지로 판단합니다. 들어 있으면 그 방에는 아직 찍은 사진이 없습니다.
- 이 주소를 꾸미기 저장의 `thumbnailUrl` 로 되돌려 보내도 오류가 아닙니다. 서버는 "사진 없음"으로 저장합니다(`null` 을 보낸 것과 같아서, 그 방에 실제 사진이 있었다면 지워집니다). 기존 사진을 유지하려면 `thumbnailUrl` 을 보내지 마세요.
- 기본 그림 파일은 서버가 지우지 않습니다.

**인기순 정렬 규칙 (조회수)**

- `viewCount`: 조회 기록 API(4.14)가 호출된 횟수입니다. 룸 상세(4.4)나 목록 조회로는 오르지 않습니다.
- 기본 정렬은 `viewCount` 내림차순, 동점이면 생성일 최신순입니다.
- `isHot`: 전체 공개 룸 중 `viewCount` 상위 3개에 표시합니다. 조회수가 0인 룸에는 붙지 않습니다.
- 방 카테고리나 사용자 조회 기록 기반 추천은 MVP 범위 밖이며 후순위입니다.

### 4.2 내 룸 목록 `GET /rooms/mine` 🔒

응답 `200`: 4.1과 동일한 항목 배열 (페이지네이션 없음). 각 항목에 다음이 추가됩니다.

```json
{
  "todayMissionDone": false,
  "pendingProofCount": 2
}
```

### 4.3 룸 생성 `POST /rooms` 🔒

```json
{
  "name": "JJJ Room",
  "description": "우리 셋의 데일리 퀘스트",
  "isPublic": false,
  "maxMembers": 10
}
```

| 필드 | 타입 | 필수 | 제약 |
|---|---|---|---|
| name | string | O | 2~20자 † |
| description | string | | 최대 100자 † |
| isPublic | boolean | O | |
| maxMembers | int | | 2~30, 기본 10 † |

응답 `201`

```json
{
  "roomId": 1,
  "name": "JJJ Room",
  "isPublic": false,
  "inviteCode": "A7K2Q9",
  "ownerId": 1
}
```

생성자는 자동으로 `OWNER` 역할의 멤버가 됩니다. `inviteCode`는 비공개 룸일 때만 발급됩니다.

### 4.4 룸 상세 `GET /rooms/{roomId}` 🔒

비공개 룸은 멤버만 조회 가능합니다.

```json
{
  "roomId": 1,
  "name": "JJJ Room",
  "description": "우리 셋의 데일리 퀘스트",
  "isPublic": false,
  "inviteCode": "A7K2Q9",
  "owner": { "userId": 1, "nickname": "정원" },
  "memberCount": 3,
  "maxMembers": 10,
  "thumbnailUrl": null,
  "viewCount": 129,
  "myRole": "OWNER",
  "todayMission": { "missionId": 10, "content": "오늘의 하늘 사진 찍기 ☁️" },
  "createdAt": "2026-11-05T09:30:00Z"
}
```

`inviteCode`는 멤버에게만 노출됩니다. `myRole`: `OWNER` | `MEMBER` | `null`(비멤버)

이 API는 `viewCount`를 올리지 않습니다. 권한 확인이나 새로고침 용도로 몇 번을 호출해도 됩니다. 조회수는 4.14로만 오릅니다.

에러: `ROOM_NOT_FOUND` (404), `FORBIDDEN` (403)

### 4.5 룸 수정 `PATCH /rooms/{roomId}` 🔒 (방장)

`name`, `description`, `isPublic`, `maxMembers` 중 보내는 것만 수정. 공개 → 비공개로 바꾸면 초대코드를 새로 발급하고, 비공개 → 공개로 바꾸면 초대코드를 제거합니다.

에러: `FORBIDDEN` (403), `MAX_MEMBERS_BELOW_CURRENT` (409, `maxMembers`를 현재 멤버 수보다 작게 바꾸려는 경우 †)

### 4.6 룸 삭제 `DELETE /rooms/{roomId}` 🔒 (방장)

응답 `204`. 멤버, 미션, 인증, 데코가 함께 삭제됩니다.

### 4.7 공개 룸 참여 `POST /rooms/{roomId}/join` 🔒

응답 `200`: 4.4 룸 상세

에러: `ROOM_NOT_PUBLIC` (403), `ALREADY_JOINED` (409), `ROOM_FULL` (409)

### 4.8 초대코드 참여 `POST /rooms/join` 🔒

```json
{ "inviteCode": "A7K2Q9" }
```

응답 `200`: 4.4 룸 상세

에러: `INVALID_INVITE_CODE` (404), `ALREADY_JOINED` (409), `ROOM_FULL` (409)

### 4.9 룸 나가기 `DELETE /rooms/{roomId}/leave` 🔒

응답 `204`. 방장은 다른 멤버가 남아 있으면 나갈 수 없습니다 (`OWNER_CANNOT_LEAVE`, 409). 4.13으로 위임한 뒤 나가거나 4.6으로 룸을 삭제합니다 †. 마지막 멤버(방장)가 나가면 룸이 삭제됩니다.

### 4.10 멤버 목록 `GET /rooms/{roomId}/members` 🔒

룸 내부 화면에서 멤버 아바타를 그릴 때 사용합니다.

```json
[
  {
    "userId": 1,
    "nickname": "정원",
    "role": "OWNER",
    "avatar": { "hair": 12, "eyes": 31, "skin": 40, "top": 5, "bottom": 3, "shoes": 8, "hat": null },
    "todayMissionDone": true,
    "joinedAt": "2026-11-05T09:30:00Z"
  }
]
```

### 4.11 초대코드 재발급 `POST /rooms/{roomId}/invite-code` 🔒 (방장)

응답 `200`: `{ "inviteCode": "Z3P8M1" }`. 기존 코드는 **즉시 무효**가 됩니다. 비공개 룸에서만 가능 (`ROOM_NOT_PRIVATE`, 409).

### 4.12 멤버 내보내기 `DELETE /rooms/{roomId}/members/{userId}` 🔒 (방장)

방장이 멤버를 룸에서 제외합니다. 자기 자신은 내보낼 수 없습니다 (4.9 또는 4.13 사용). 내보낸 멤버가 이미 받은 인증·보상 기록은 유지됩니다.

응답 `204`

에러: `FORBIDDEN` (403, 방장 아님), `NOT_A_MEMBER` (404, 대상이 멤버가 아님), `CANNOT_KICK_SELF` (409)

### 4.13 방장 위임 `POST /rooms/{roomId}/transfer-owner` 🔒 (방장)

```json
{ "userId": 2 }
```

대상은 현재 룸 멤버여야 합니다. 성공 시 `rooms.owner_id`와 `room_members.role`을 함께 갱신하고, 기존 방장은 `MEMBER`로 남습니다.

응답 `200`: 4.4 룸 상세

에러: `FORBIDDEN` (403), `NOT_A_MEMBER` (404, 대상이 멤버가 아님), `ALREADY_OWNER` (409, 자기 자신에게 위임)

### 4.14 조회 기록 `POST /rooms/{roomId}/view` 🔒

사용자가 룸을 구경했다는 것을 서버에 알립니다. 호출할 때마다 해당 룸의 `viewCount`가 1 오릅니다. 요청 본문은 없습니다.

- 호출 시점: 공개 룸 목록에서 룸을 눌러 들어갈 때 한 번. 새로고침, 미션 화면, 권한 확인에서는 호출하지 않습니다.
- 같은 사람이 다시 들어오면 다시 셉니다(중복 제거 없음).
- 비공개 룸은 멤버만 호출할 수 있습니다.

응답 `200`

```json
{ "roomId": 3, "viewCount": 129 }
```

에러: `ROOM_NOT_FOUND` (404), `FORBIDDEN` (403, 비공개 룸의 비멤버)

---

## 5. 미션 (Mission)

미션은 두 종류입니다.

| type | 생성 주체 | 보상 | 설명 |
|---|---|---|---|
| `APP` | 서버 (매일 자동) | 코인 (템플릿별 금액, 기본 50 †) | 룸마다 하루 1개, 미션 풀(`mission_templates`)에서 랜덤 선정. 승인은 룸 멤버 투표 |
| `MEMBER` | 룸 멤버 | 코인 (생성자가 설정) | 멤버가 친구에게 보내는 미션. 특정 멤버를 대상으로 지정하거나 룸 전체 대상. **승인·거절은 생성자만** |

**APP 미션 생성 규칙 (서버 핵심 로직)**

- 매일 KST 00:00에 모든 룸에 대해 그날의 APP 미션을 1개 생성합니다.
- 같은 룸에서 최근 14일 내에 나온 템플릿은 제외하고 랜덤 선정합니다 †. 제외하고 남는 템플릿이 없으면 활성 템플릿 전체에서 다시 선정합니다 †.
- 스케줄러가 돌기 전에 조회 요청이 오면 그 시점에 생성합니다 (lazy 생성). 두 경로가 동시에 들어와도 `(room_id, date)` 유니크 제약으로 하루 1개만 보장합니다.

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/rooms/{roomId}/missions` | 룸 미션 목록 | 🔒 멤버 |
| GET | `/rooms/{roomId}/missions/today` | 오늘의 APP 미션 | 🔒 멤버 |
| POST | `/rooms/{roomId}/missions` | 멤버 미션 생성 | 🔒 멤버 |
| GET | `/missions/{missionId}` | 미션 상세 | 🔒 멤버 |
| PATCH | `/missions/{missionId}` | 멤버 미션 수정 (작성자) | 🔒 |
| DELETE | `/missions/{missionId}` | 멤버 미션 삭제 (작성자/방장) | 🔒 |
| GET | `/missions/mine` | 내 룸 전체의 진행 중 미션 (하단 탭 Missions) | 🔒 |

### 5.1 룸 미션 목록 `GET /rooms/{roomId}/missions` 🔒

쿼리: `status` = `ACTIVE`(기본) | `EXPIRED` | `ALL`, `type` = `APP` | `MEMBER` | 생략(전체), 페이지네이션

정렬(v0.13): `status=ACTIVE`(기본)는 마감이 가까운 순, `EXPIRED`와 `ALL`은 **최근 것부터**(마감 내림차순)입니다.

```json
{
  "content": [
    {
      "missionId": 10,
      "type": "APP",
      "content": "오늘의 하늘 사진 찍기 ☁️",
      "reward": { "type": "COIN", "amount": 50 },
      "createdBy": null,
      "assignee": null,
      "date": "2026-11-05",
      "dueAt": "2026-11-05T14:59:59Z",
      "myProof": { "proofId": 55, "status": "APPROVED" },
      "proofCount": 2,
      "createdAt": "2026-11-04T15:00:00Z"
    },
    {
      "missionId": 11,
      "type": "MEMBER",
      "content": "10분 이상 산책하기",
      "reward": { "type": "COIN", "amount": 100 },
      "createdBy": { "userId": 2, "nickname": "진영" },
      "assignee": { "userId": 1, "nickname": "정원" },
      "date": null,
      "dueAt": "2026-11-07T14:59:59Z",
      "myProof": null,
      "proofCount": 0,
      "createdAt": "2026-11-05T01:20:00Z"
    }
  ],
  "page": 0, "size": 20, "totalElements": 2, "totalPages": 1
}
```

`myProof`: 요청자가 제출한 인증이 있으면 상태 요약, 없으면 `null`.
`assignee`: MEMBER 미션의 대상 멤버 `{ "userId", "nickname" }`. 룸 전체 대상이면 `null`. APP 미션은 항상 `null`. (v0.3 추가 필드, 5.1 예시의 MEMBER 항목에 포함)
`reward`: v0.3부터 두 type 모두 `{ "type": "COIN", "amount": n }`입니다.

### 5.2 오늘의 APP 미션 `GET /rooms/{roomId}/missions/today` 🔒

응답 `200`: 5.1의 단일 미션 객체 (없으면 이 시점에 생성해서 반환)

### 5.3 멤버 미션 생성 `POST /rooms/{roomId}/missions` 🔒

```json
{
  "content": "10분 이상 산책하기",
  "rewardCoins": 100,
  "dueAt": "2026-11-07T14:59:59Z",
  "assigneeUserId": 2
}
```

| 필드 | 타입 | 필수 | 제약 |
|---|---|---|---|
| content | string | O | 2~100자 † |
| rewardCoins | int | O | 10~500, 10단위 † |
| dueAt | datetime | | 미래 시각, **30일 이내**(v0.13), 기본 생성 후 7일 †. `Z` 또는 `+09:00` 같은 오프셋을 반드시 붙입니다 |
| assigneeUserId | long | | 대상 멤버. 생략하면 룸 전체 대상. 본인 지정 불가, 룸 멤버여야 함 |

규칙
- 생성자는 자기 미션에 인증을 올릴 수 없습니다 (`CREATOR_CANNOT_SUBMIT`, 403).
- 대상이 지정된 미션은 그 멤버만 인증할 수 있습니다 (`NOT_MISSION_ASSIGNEE`, 403). 대상이 없으면 생성자를 제외한 모든 멤버가 인증할 수 있습니다 †.
- 승인·거절은 생성자만 합니다 (6장).

응답 `201`: 5.1의 단일 미션 객체

에러 추가: `NOT_A_MEMBER` (404, 대상이 룸 멤버가 아님), `VALIDATION_ERROR` (400, 본인을 대상으로 지정), `CANNOT_SEND_MISSION` (403, 대상이 나를 차단함. 13.2, v0.21)

에러: `FORBIDDEN` (403, 멤버 아님), `VALIDATION_ERROR` (400)

### 5.4 미션 상세 `GET /missions/{missionId}` 🔒

5.1의 단일 미션 객체 + 아래 필드

```json
{
  "proofs": [
    { "proofId": 55, "user": { "userId": 1, "nickname": "정원" }, "status": "APPROVED", "thumbnailUrl": "...", "createdAt": "..." }
  ]
}
```

### 5.5 ~ 5.6 수정 / 삭제

- `PATCH /missions/{missionId}`: `content`, `dueAt` 수정. **대기 중이거나 승인된** 인증이 있으면 수정 불가 (`MISSION_HAS_PROOFS`, 409). 거절·만료된 인증만 있으면 수정할 수 있습니다(v0.13). APP 미션은 수정 불가 (`APP_MISSION_IMMUTABLE`, 409). 응답 `200`: 미션 객체.
- `DELETE /missions/{missionId}`: 작성자 또는 방장. **대기 중이거나 승인된** 인증이 있으면 삭제 불가 (`MISSION_HAS_PROOFS`, 409) †. 거절·만료된 인증만 있으면 그 인증과 함께 삭제됩니다(v0.13). APP 미션은 삭제 불가. 응답 `204`.
- 내용과 룸 이름은 **앞뒤 공백을 뗀 뒤** 길이를 검사합니다. 공백만 보내면 400 입니다.

### 5.7 내 미션 모아보기 `GET /missions/mine` 🔒

하단 탭 Missions 화면용. 내가 속한 모든 룸의 `ACTIVE` 미션을 룸 정보와 함께 반환합니다.

```json
[
  {
    "room": { "roomId": 1, "name": "JJJ Room" },
    "missions": [ /* 5.1 미션 객체 */ ]
  }
]
```

---

## 6. 인증 제출 (Proof)

미션 수행 증거(사진/영상/텍스트)를 올리고 멤버 승인을 받는 흐름입니다.

**승인 규칙 (서버 핵심 로직)**

- **MEMBER 미션**: 승인·거절은 **미션 생성자만** 합니다. 생성자의 한 표로 즉시 확정됩니다 (`required` = 1). 생성자가 아닌 멤버가 투표하면 `NOT_MISSION_APPROVER` (403).
- **APP 미션**: 제출자 본인을 제외한 룸 멤버가 투표합니다. **승인 수가 `ceil((멤버 수 - 1) / 2)` 이상**이면 `APPROVED`로 확정합니다 †. 멤버가 혼자인 룸은 제출 즉시 자동 승인됩니다 †.
- 확정되면 즉시 보상을 지급합니다. 거절 수가 같은 기준에 도달하면 `REJECTED`로 확정합니다. 거절된 미션은 다시 제출할 수 있습니다.
- 확정 전까지는 `PENDING`이며, 미션 마감 후 24시간이 지나도 미확정이면 `EXPIRED`로 처리합니다 †.
- 보상 지급은 인증 확정과 **같은 트랜잭션**에서 처리하며, 한 인증당 1회만 지급됩니다. 동시 투표로 두 요청이 같은 시점에 확정 조건을 만족해도 행 잠금(`SELECT … FOR UPDATE`)으로 한 번만 확정·지급합니다.
- 핵심 범위(MVP)는 사진·텍스트 인증입니다. 5초 영상 인증과 이모지 리액션은 P1이며 같은 엔드포인트를 씁니다.

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| POST | `/uploads` | 이미지/영상 업로드 (URL 반환) | 🔒 |
| POST | `/missions/{missionId}/proofs` | 인증 제출 | 🔒 멤버 |
| GET | `/proofs/{proofId}` | 인증 상세 (스토리 보기) | 🔒 멤버 |
| DELETE | `/proofs/{proofId}` | 인증 삭제 (PENDING 상태, 본인) | 🔒 |
| POST | `/proofs/{proofId}/approve` | 승인 | 🔒 멤버 |
| POST | `/proofs/{proofId}/reject` | 거절 | 🔒 멤버 |
| POST | `/proofs/{proofId}/reactions` | 리액션 (이모지) | 🔒 멤버 |
| DELETE | `/proofs/{proofId}/reactions` | 리액션 취소 | 🔒 멤버 |
| GET | `/rooms/{roomId}/feed` | 룸 피드 (스토리 링용, 최근 인증) | 🔒 멤버 |
| GET | `/rooms/{roomId}/proofs/pending` | 내가 승인해야 할 인증 목록 | 🔒 멤버 |

### 6.1 파일 업로드 `POST /uploads` 🔒

`multipart/form-data`

| 필드 | 설명 |
|---|---|
| file | 이미지(jpg, png, webp, 최대 10MB †, 1억 화소 이하) 또는 영상(mp4, **최대 5초**, 최대 10MB †). 파트의 `Content-Type` 을 `image/jpeg`, `image/png`, `image/webp`, `video/mp4` 중 하나로 반드시 지정합니다 |
| purpose | `PROOF` \| `ROOM_THUMBNAIL` |

응답 `201`

```json
{
  "url": "https://storage.example.com/proofs/2026/11/05/uuid.jpg",
  "thumbnailUrl": "https://storage.example.com/proofs/2026/11/05/uuid_thumb.jpg",
  "mediaType": "IMAGE",
  "width": 1080,
  "height": 1920
}
```

영상 길이(5초)는 클라이언트가 촬영·트리밍 단계에서 보장하고, 서버는 형식과 용량만 검사합니다 †.

에러: `FILE_TOO_LARGE` (400), `UNSUPPORTED_MEDIA_TYPE` (400), `FILE_EMPTY` (400)

> 구현 메모: 초기에는 서버 로컬 디스크에 저장하고 `/files/**`로 서빙합니다. 배포 시 Firebase Storage 또는 S3로 교체할 수 있도록 `StorageService` 인터페이스로 분리합니다.

응답의 `width`, `height` 는 **화면에 보이는 방향** 기준입니다(v0.14): 세로로 찍은 폰 사진은 EXIF 방향을 반영해 세로 크기로 알려 주고, 썸네일도 세워서 저장합니다. 영상과 서버가 읽지 못하는 이미지(webp 등)는 `thumbnailUrl`, `width`, `height` 가 `null` 입니다.

### 6.2 인증 제출 `POST /missions/{missionId}/proofs` 🔒

```json
{
  "mediaUrl": "https://storage.example.com/proofs/.../uuid.jpg",
  "thumbnailUrl": "https://storage.example.com/proofs/.../uuid_thumb.jpg",
  "mediaType": "IMAGE",
  "text": "오늘 노을 진짜 예뻤음"
}
```

| 필드 | 타입 | 필수 | 제약 |
|---|---|---|---|
| mediaUrl | string | △ | `mediaUrl` 또는 `text` 중 하나는 필수 |
| thumbnailUrl | string | | |
| mediaType | `IMAGE` \| `TEXT` \| `VIDEO`(후순위) | O | |
| text | string | △ | 최대 300자 † |

응답 `201`

```json
{
  "proofId": 55,
  "missionId": 10,
  "user": { "userId": 1, "nickname": "정원", "avatar": { "...": "..." } },
  "mediaUrl": "...",
  "thumbnailUrl": "...",
  "mediaType": "IMAGE",
  "text": "오늘 노을 진짜 예뻤음",
  "status": "PENDING",
  "approval": { "approved": 0, "rejected": 0, "required": 1, "myVote": null },
  "reactions": [],
  "createdAt": "2026-11-05T10:00:00Z"
}
```

에러: `MISSION_EXPIRED` (409), `PROOF_ALREADY_SUBMITTED` (409, 같은 미션에 PENDING/APPROVED 인증이 이미 있음), `FORBIDDEN` (403)

### 6.3 인증 상세 `GET /proofs/{proofId}` 🔒

응답 `200`: 6.2 응답 + `mission` 요약 + `room` 요약

```json
{
  "mission": { "missionId": 10, "type": "APP", "content": "오늘의 하늘 사진 찍기 ☁️" },
  "room": { "roomId": 1, "name": "JJJ Room" },
  "approval": {
    "approved": 2, "rejected": 0, "required": 1, "myVote": "APPROVE",
    "voters": [ { "userId": 2, "nickname": "진영", "vote": "APPROVE" } ]
  },
  "reactions": [
    { "emoji": "❤️", "count": 2, "reacted": true },
    { "emoji": "🔥", "count": 1, "reacted": false }
  ]
}
```

### 6.4 승인 / 거절 `POST /proofs/{proofId}/approve` · `/reject` 🔒

요청 본문 없음. 본인 인증에는 투표할 수 없습니다. 확정 전에는 이미 투표한 경우 투표를 변경합니다 †.

응답 `200`

```json
{
  "proofId": 55,
  "status": "APPROVED",
  "approval": { "approved": 2, "rejected": 0, "required": 1, "myVote": "APPROVE" },
  "rewardGranted": { "type": "COIN", "amount": 100, "streakBonus": 0 }
}
```

`rewardGranted`: 이 투표로 인증이 확정되어 보상이 지급된 경우에만 포함. `streakBonus`는 이 승인으로 연속 달성 보너스가 함께 지급됐을 때 그 금액(없으면 0).

에러: `CANNOT_VOTE_OWN_PROOF` (403), `PROOF_ALREADY_FINALIZED` (409)

### 6.5 리액션 `POST /proofs/{proofId}/reactions` 🔒

```json
{ "emoji": "❤️" }
```

허용 이모지: `❤️ 🔥 👏 😂 😮` (서버 화이트리스트 †). 한 사용자가 한 인증에 같은 이모지는 1번만. 응답 `200`: 리액션 목록. 취소는 `DELETE` + 같은 본문.

### 6.6 룸 피드 `GET /rooms/{roomId}/feed` 🔒

홈 화면 **스토리 링**과 룸 내부 **Feed 탭**에 사용합니다. 최근 24시간 인증이 기본, 쿼리 `since`(datetime)로 조정 가능. 페이지네이션, 최신순.

```json
{
  "content": [
    {
      "proofId": 55,
      "user": { "userId": 1, "nickname": "정원", "avatar": { "...": "..." } },
      "mission": { "missionId": 10, "content": "오늘의 하늘 사진 찍기 ☁️" },
      "mediaType": "IMAGE",
      "thumbnailUrl": "...",
      "status": "APPROVED",
      "viewed": false,
      "createdAt": "2026-11-05T10:00:00Z"
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`viewed`: 요청자가 6.3 상세를 조회한 적이 있는지 (스토리 링 읽음 표시용).

내가 **차단한 사용자의 인증**과 내가 **신고한 인증**은 목록에서 빠집니다 (13장). `totalElements` 도 빠진 뒤의 수입니다.

### 6.7 승인 대기 목록 `GET /rooms/{roomId}/proofs/pending` 🔒

내가 아직 투표하지 않은 `PENDING` 인증 목록. 본인이 제출한 인증은 제외합니다 †. 응답 형식은 6.6과 동일.

6.6과 같이 차단한 사용자의 인증과 신고한 인증은 빠지고, 내 룸 목록(4.2)의 `pendingProofCount` 에서도 빠집니다.

### 6.8 인증 삭제 `DELETE /proofs/{proofId}` 🔒

제출자 본인이 `PENDING` 상태의 인증만 삭제할 수 있습니다. 연결된 투표(`proof_votes`)와 리액션, 조회 기록, 알림, 올린 파일(사진·영상·썸네일)도 함께 삭제됩니다(파일 삭제는 v0.21).

응답 `204`

에러: `FORBIDDEN` (403, 타인의 인증), `PROOF_ALREADY_FINALIZED` (409, 이미 확정된 인증) †

---

## 7. 보상 · 상점 (Reward / Shop)

**보상 지급 규칙**

| 미션 type | 보상 | 지급 시점 |
|---|---|---|
| APP | 템플릿에 설정된 코인 (기본 50 †) | 인증 APPROVED 확정 시 |
| MEMBER | 미션에 설정된 코인 | 인증 APPROVED 확정 시 |
| 연속 달성 보너스 | 연속 달성 일수가 7의 배수에 도달할 때마다 +100 코인 † | 그날 첫 APPROVED 확정 시 |

**연속 달성(streak) 규칙** †
- KST 기준 하루에 APPROVED 인증이 1건 이상이면 그날은 달성입니다 (APP·MEMBER 구분 없음).
- 어제가 달성이면 `current + 1`, 아니면 `1`로 리셋됩니다. `longest`는 최대값을 유지합니다.
- 하루에 여러 건 승인돼도 streak는 1만 오르고 보너스도 1회만 지급됩니다.

아이템은 미션 보상이 아니라 **상점에서 코인으로 구매**합니다. 모든 코인 변동은 `coin_transactions`에 기록합니다 (`MISSION_REWARD`, `STREAK_BONUS`, `PURCHASE`, `REFUND`). `REFUND`는 운영상 회수한 아이템의 환불입니다(v0.4에서 임시 아바타 아이템 교체 시 1회 사용).

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/shop/items` | 상점 아이템 목록 | 🔒 |
| GET | `/shop/items/batch?ids=` | 여러 아이템 한 번에 조회 | 🔒 |
| GET | `/shop/items/{itemId}` | 아이템 상세 | 🔒 |
| POST | `/shop/items/{itemId}/purchase` | 아이템 구매 | 🔒 |
| GET | `/users/me/items` | 내 보유 아이템 | 🔒 |
| GET | `/users/me/coins/transactions` | 코인 내역 | 🔒 |

### 7.1 상점 목록 `GET /shop/items` 🔒

쿼리: `type` = `AVATAR` | `FURNITURE`, `category`, 페이지네이션. 기본 정렬 `price,asc`.

| type | category |
|---|---|
| `AVATAR` | `HAIR`, `EYES`, `SKIN`, `TOP`, `BOTTOM`, `SHOES`, `HAT` (아바타 슬롯과 1:1) |
| `FURNITURE` | `DESK`, `CHAIR`, `BED`, `STORAGE`, `DECO`, `WALL`, `FLOOR` |

```json
{
  "content": [
    {
      "itemId": 105,
      "name": "베리 카디건",
      "type": "AVATAR",
      "category": "TOP",
      "price": 180,
      "imageUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/avatar/girl/DQ_Top_BerryCardigan.png",
      "modelUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/avatar/girl/DQ_Top_BerryCardigan.glb",
      "isDefault": false,
      "owned": false,
      "code": "DQ_Top_BerryCardigan",
      "gender": "FEMALE",
      "thumbnailUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/avatar/girl/DQ_Top_BerryCardigan.png"
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

**체형 필터**: 아바타 아이템은 **내 체형(`gender`) 것만** 나옵니다. 가구처럼 `gender`가 `null`인 공용 아이템은 항상 나옵니다. 성별을 아직 정하지 않은 계정에는 아바타 아이템이 나오지 않습니다.

`code`: 에셋 고유 코드. 아바타는 GLB 파일 이름(= Blender 오브젝트 이름), 가구는 에셋 ID(`sofa_oat` 등)입니다. `gender`: 착용 가능한 체형, `null`이면 공용.
`isDefault`: 자동 지급되는 기본 아이템(가격 0, 상점에서는 보유 상태로 표시). 공용 기본 아이템(기본 방 `room_16x16`)은 가입할 때, 체형별 기본 아이템은 성별 확정 시 지급됩니다.
`thumbnailUrl`(v0.7): 상점 카드용 512×512 투명 PNG. **상점 화면에서는 이 값을 쓰고, `null`이면 `imageUrl`로 대신합니다.** 7.1.1, 7.3(내 아이템), 8장의 `item`에도 같은 필드가 있습니다.
`imageUrl`: 아바타는 512×512 투명 PNG 썸네일(`thumbnailUrl`과 같은 주소), 가구는 방에 놓는 0° 그림(여백 없는 작은 PNG). 가구의 `imageUrl`은 방향별 파일명의 기준이라 바뀌지 않습니다.
`modelUrl`: 3D GLB. 모두 전체 주소(S3)이고 파일이 바뀌면 주소도 바뀌므로 **기기에 영구 캐시해도 됩니다** (`Cache-Control: immutable`, 1년). 모든 파츠는 원점(발 사이 바닥)이 같아 위치·크기 조정 없이 겹치면 맞습니다.

가구 아이템 (v0.6, 51종): 16×16칸 방 1종 + 가구 50종. 파일은 `items/furniture/{code}/` 아래에 있습니다.

| 파일 | 설명 |
|---|---|
| `{code}.png` | 0° 그림. `imageUrl`이 가리키는 파일 |
| `{code}_r090.png`, `{code}_r180.png`, `{code}_r270.png` | 나머지 방향. `imageUrl`의 `.png` 앞에 접미사를 붙여 찾습니다 |
| `{code}.glb` | 3D 모델. `modelUrl` |
| `{code}_thumb.png` | 상점용 512×512 썸네일. `thumbnailUrl` |

- `room_16x16`은 `FLOOR` 카테고리의 **배경 아이템**이며 기본 지급됩니다(가격 0). 방향별 PNG는 없고 썸네일은 있습니다.
- 가구 50종의 카테고리: `DESK` 6, `CHAIR` 9, `BED` 1, `STORAGE` 11, `DECO` 23(러그 `rug_sage` 포함). 가격 100~450코인.
- 점유 칸·앵커 등 배치 정보는 서버에 없습니다. 앱이 `code`로 자체 카탈로그에서 찾습니다.

아바타 아이템 구성 (체형별)

| category | MALE | FEMALE | 가격 |
|---|---|---|---|
| `SKIN` (몸통 모델) | 3 (모두 기본) | 3 (모두 기본) | 0 |
| `EYES` | 기본 1 + 8 | 기본 1 + 10 | 60 |
| `HAIR` | 기본 1 + 8 | 기본 1 + 7 | 150 |
| `TOP` | 기본 1 + 8 | 기본 1 + 7 | 180 |
| `BOTTOM` | 기본 1 + 8 | 기본 1 + 7 | 120 |
| `SHOES` | 기본 1 + 8 | 기본 1 + 7 | 120 |
| `HAT` | 기본 1 + 8 | 기본 1 + 7 | 100 |

### 7.1.1 여러 아이템 조회 `GET /shop/items/batch?ids=1,2,3` 🔒

`ids`에 아이템 ID를 쉼표로 보냅니다(최대 100개, 초과 시 `VALIDATION_ERROR`). 응답은 7.1의 아이템 객체 **배열**(ID 오름차순)이며 **체형으로 거르지 않습니다.** 룸 멤버·피드 등에서 다른 사용자의 `avatar`(아이템 ID 7개)를 3D로 그릴 때 `modelUrl`을 한 번에 얻는 용도입니다. 없는 ID는 결과에서 빠집니다.


### 7.2 구매 `POST /shop/items/{itemId}/purchase` 🔒

요청 본문 없음. 응답 `200`

```json
{ "itemId": 21, "remainingCoins": 150 }
```

에러: `INSUFFICIENT_COINS` (409), `ITEM_ALREADY_OWNED` (409), `ITEM_GENDER_MISMATCH` (409, 내 체형용이 아닌 아바타 아이템이거나 아직 성별을 정하지 않음)

중복 방지: 구매는 사용자 행 잠금 안에서 잔액 확인 → 차감 → `user_items` 생성 → `coin_transactions` 기록을 한 트랜잭션으로 처리하고, `user_items (user_id, item_id)` 유니크로 같은 아이템 이중 지급을 막습니다. 같은 요청이 연달아 와도 두 번째는 `ITEM_ALREADY_OWNED`를 받습니다.

### 7.3 내 아이템 `GET /users/me/items` 🔒

쿼리: `type`, `category`. 응답: 7.1의 아이템 객체 배열 + `acquiredAt`, `acquiredBy`(`SHOP` | `DEFAULT`), `equipped`(아바타 아이템이 현재 착용 중인지)

### 7.4 코인 내역 `GET /users/me/coins/transactions` 🔒

```json
{
  "content": [
    { "transactionId": 9, "amount": 100, "balanceAfter": 350, "reason": "MISSION_REWARD", "refId": 55, "createdAt": "..." },
    { "transactionId": 8, "amount": -200, "balanceAfter": 250, "reason": "PURCHASE", "refId": 21, "createdAt": "..." }
  ],
  "page": 0, "size": 20, "totalElements": 2, "totalPages": 1
}
```

---

## 8. 데코 (Decor)

룸 안에 가구를 배치합니다. 배치 좌표는 클라이언트 캔버스(또는 방 바닥 평면) 기준 **0.0~1.0 비율**로 저장해 화면 크기와 2D/3D 렌더링 방식에 독립적으로 만듭니다.

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/rooms/{roomId}/decorations` | 배치 목록 | 🔒 공개 룸은 누구나, 비공개 룸은 멤버 |
| PUT | `/rooms/{roomId}/decorations` | 배치 전체 저장 (덮어쓰기) | 🔒 멤버 |
| GET | `/rooms/{roomId}/decorations/available` | 멤버들이 보유한 가구 중 배치 가능한 목록 | 🔒 멤버 |
| GET | `/users/me/decorations` | 내 방(개인 방) 조회 | 🔒 |
| PUT | `/users/me/decorations` | 내 방 저장 (덮어쓰기) | 🔒 |
| GET | `/users/me/decorations/available` | 내 방에 놓을 수 있는 가구·배경 | 🔒 |
| GET | `/users/{userId}/decorations` | 다른 사람 방 보기 (읽기 전용) | 🔒 |

### 8.1 배치 목록 `GET /rooms/{roomId}/decorations` 🔒

조회 권한(v0.18)은 룸 상세(4.4)와 같습니다. 공개 룸은 멤버가 아니어도 볼 수 있고(공개 룸 둘러보기), 비공개 룸은 멤버만 봅니다. 저장(8.2)과 배치 가능한 가구(8.3)는 그대로 멤버만 됩니다.

에러: `ROOM_NOT_FOUND` (404), `FORBIDDEN` (403, 비공개 룸의 비멤버)

```json
{
  "roomId": 1,
  "background": {
    "itemId": 138, "name": "기본 방", "category": "FLOOR", "code": "room_16x16",
    "imageUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/room_16x16/room_16x16.png",
    "modelUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/room_16x16/room_16x16.glb"
  },
  "placements": [
    {
      "placementId": 101,
      "item": {
        "itemId": 142, "name": "오크 서랍 책상", "category": "DESK", "code": "desk_oak",
        "imageUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/desk_oak/desk_oak.png",
        "modelUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/desk_oak/desk_oak.glb",
        "thumbnailUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/desk_oak/desk_oak_thumb.png"
      },
      "ownerId": 1,
      "x": 0.4375,
      "y": 0.1875,
      "z": 2,
      "rotation": 90
    }
  ],
  "thumbnailUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/rooms/2026/11/29/uuid.png",
  "updatedAt": "2026-11-05T11:00:00Z",
  "updatedBy": { "userId": 1, "nickname": "정원" }
}
```

`thumbnailUrl`(v0.17): 룸 대표 사진. 없으면 기본 빈 방 그림(4.1, v0.20).

`item.thumbnailUrl`(v0.7): 가구 고르기 목록에 쓸 썸네일. 방에 그릴 때는 `imageUrl`을 씁니다. `item.code`(v0.6): 에셋 ID. 8.3의 `item`에도 같은 필드가 있습니다. `background`가 `null`이면 배경을 고르지 않은 룸입니다.

### 8.2 배치 저장 `PUT /rooms/{roomId}/decorations` 🔒

편집 화면에서 완료 버튼을 누를 때 전체 배치를 한 번에 보냅니다.

```json
{
  "backgroundItemId": 138,
  "placements": [
    { "itemId": 142, "x": 0.4375, "y": 0.1875, "z": 2, "rotation": 90 }
  ],
  "thumbnailUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/rooms/2026/11/29/uuid.png"
}
```

`rotation`: 0~359 정수(도), 기본 0. 2D에서는 90도 단위로, 3D에서는 자유 각도로 써도 됩니다. `z`는 겹침 순서(2D) 또는 높이 단계(3D)로 클라이언트가 해석합니다.

**보내지 않은 항목은 그대로 둡니다**(v0.14).

| 필드 | 생략 | `null` | 값 |
|---|---|---|---|
| `backgroundItemId` | 배경 유지 | 배경 없음 | 그 아이템으로 변경 |
| `placements` | 배치 유지 | 배치 유지 | 그 목록으로 **전체 교체** (`[]` 이면 전부 치움) |
| `thumbnailUrl` | 사진 유지 | 사진 없음 | 그 사진으로 변경 |

**룸 대표 사진 `thumbnailUrl`(v0.17)**

공개 룸 목록 카드에 보여 줄 방 사진입니다. 서버는 방을 그리지 못하므로 앱이 찍어서 보냅니다.

1. 저장 직전에 꾸민 방 화면을 이미지로 캡처합니다(가로 800px 이하 권장).
2. `POST /uploads` 에 `purpose=ROOM_THUMBNAIL` 로 올립니다(6.1).
3. 응답의 `url` 또는 `thumbnailUrl`(서버가 만든 400px JPG) 중 하나를 이 필드에 담아 저장합니다.
4. 4.1·4.2 목록, 4.4 상세, 8.1 의 `thumbnailUrl` 에 그 주소가 나옵니다.

- 받는 주소는 2번으로 올린 파일뿐입니다. 외부 주소, 인증 사진, 다른 룸이 쓰는 사진은 `VALIDATION_ERROR`(400)입니다.
- 사진이 바뀌거나 `null` 이 되면 옛 파일은 서버가 지웁니다(원본과 400px 썸네일 모두). 룸이 삭제될 때도 지웁니다. 같은 주소를 다시 보내면 아무 일도 없습니다.
- 서버 썸네일은 투명한 부분이 흰색으로 채워집니다. 투명을 살리려면 `url` 을 쓰고, 그렇지 않으면 캡처할 때 배경색을 깔아 주세요.
- 업로드만 하고 저장하지 않은 파일은 지워지지 않으니, 저장을 누를 때만 올려 주세요.

`z`: 0~100 정수, 기본 0. `rotation`: 0~359 정수, 기본 0. 두 값은 `null` 로 보내지 말고 생략하세요.

`x`, `y`: 0.0~1.0, 소수 4자리까지 저장. 16×16 방에서는 `gridX/16`, `gridY/16`(0~0.9375, 0.0625 단위)으로 씁니다. 칸 겹침과 범위 검사는 앱이 합니다(서버는 값의 범위만 확인).
`backgroundItemId`: 룸 멤버 중 누군가가 보유한 `WALL`/`FLOOR` 아이템. 기본 방(`room_16x16`)은 모든 사용자가 보유합니다.

에러: `ITEM_NOT_FOUND`(404, 없는 아이템이거나 가구가 아님), `VALIDATION_ERROR`(400, 배경이 WALL/FLOOR 가 아님 또는 값 범위), `ITEM_NOT_OWNED_IN_ROOM`(403).

규칙: `itemId`는 **룸 멤버 중 누군가가 보유한** 가구여야 합니다 (`ITEM_NOT_OWNED_IN_ROOM`, 403). 같은 아이템을 여러 개 배치하려면 보유 수량만큼만 가능합니다. 응답 `200`: 8.1 형식.

> 동시 편집 충돌은 MVP에서 "마지막 저장 우선"으로 처리하고, 응답의 `updatedBy`로 누가 바꿨는지만 보여줍니다.

### 8.4 내 방 조회 `GET /users/me/decorations` 🔒 (v0.19)

사람마다 방이 하나씩 있습니다(개인 방). 그룹 방(8.1~8.3)과 저장이 따로라서, 그룹 방에 놓은 가구를 내 방에도 놓을 수 있습니다.

응답 `200`: 8.1 과 같은 모양이고, `roomId` 대신 방 주인의 `userId` 가 있습니다.

```json
{
  "userId": 1,
  "background": { "itemId": 138, "name": "기본 방", "category": "FLOOR", "code": "room_16x16", "imageUrl": "...", "modelUrl": "...", "thumbnailUrl": null },
  "placements": [
    { "placementId": 7, "item": { "itemId": 142, "name": "오크 서랍 책상", "category": "DESK", "code": "desk_oak", "imageUrl": "...", "modelUrl": "...", "thumbnailUrl": "..." },
      "ownerId": 1, "x": 0.4375, "y": 0.1875, "z": 2, "rotation": 90 }
  ],
  "thumbnailUrl": "https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/rooms/2026/12/01/uuid_thumb.jpg",
  "updatedAt": "2026-12-01T03:00:00Z",
  "updatedBy": { "userId": 1, "nickname": "정원" }
}
```

- 한 번도 저장하지 않았으면 빈 방입니다: `background: null`, `placements: []`, `updatedAt: null`, `updatedBy: null`. `thumbnailUrl` 은 기본 빈 방 그림(4.1, v0.20)입니다.
- `roomId` 는 없습니다. `ownerId` 와 `updatedBy` 는 언제나 방 주인입니다.

### 8.5 내 방 저장 `PUT /users/me/decorations` 🔒 (v0.19)

본문과 값 범위는 8.2 와 같습니다(`backgroundItemId`, `placements`, `thumbnailUrl`. 보내지 않은 항목은 그대로 둡니다). 응답 `200`: 8.4 형식.

- **내가 가진 가구만** 놓을 수 있습니다. 배경도 내가 가진 `WALL`/`FLOOR` 아이템이어야 합니다. 기본 방(`room_16x16`)은 모든 사용자가 가지고 있습니다.
- **같은 가구는 하나만** 놓을 수 있습니다. 상점에서 같은 아이템을 두 번 살 수 없어 한 사람이 가진 수가 언제나 1이기 때문입니다.
- 위 두 경우는 `ITEM_NOT_OWNED`(403)이고, `message` 에 가구 이름이 들어 있습니다(예: `"테스트 러그을(를) 보유하고 있지 않습니다."`, `"…은(는) 보유 수(1)를 넘겨 배치할 수 없습니다."`).
- `thumbnailUrl` 은 8.2 와 같습니다. `POST /uploads` 에 `purpose=ROOM_THUMBNAIL` 그대로 올린 주소를 보냅니다. 다른 방(그룹 방, 남의 개인 방)이 쓰는 사진은 `VALIDATION_ERROR`(400)입니다. 사진이 바뀌면 옛 파일은 서버가 지웁니다.
- 거절된 저장은 아무것도 바꾸지 않습니다.

에러: `ITEM_NOT_OWNED`(403), `ITEM_NOT_FOUND`(404, 없는 아이템이거나 가구가 아님), `VALIDATION_ERROR`(400, 값 범위 / 배경이 WALL·FLOOR 가 아님 / 받지 않는 사진 주소)

### 8.6 내 방에 놓을 수 있는 것 `GET /users/me/decorations/available` 🔒 (v0.19)

응답 `200`: 8.3 과 같은 모양의 배열 `[{ item, ownerCount, placedCount, owners }]`. 내가 가진 가구와 배경만 나옵니다. `ownerCount` 는 언제나 1, `owners` 는 나 한 명, `placedCount` 는 내 방에 놓인 수(0 또는 1)입니다.

### 8.7 다른 사람 방 보기 `GET /users/{userId}/decorations` 🔒 (v0.19)

로그인한 누구나 볼 수 있습니다(공개 프로필 3.3 과 같은 범위). 읽기 전용이고 응답은 8.4 형식입니다. 저장한 적이 없는 사람은 빈 방으로 옵니다.

에러: `USER_NOT_FOUND`(404, 없는 사용자 또는 탈퇴한 사용자)

---

## 9. 알림 (Notification)

이벤트가 일어나면 수신자별로 **알림 행을 저장**하고(알림함), FCM 토큰이 등록된 기기에는 **푸시**를 보냅니다. 푸시는 트랜잭션 커밋 후에만 나가고, 실패해도 원래 요청에는 영향이 없습니다. 푸시는 요청과 별도의 스레드에서 보내므로 FCM 이 느려도 API 응답은 늦어지지 않습니다.
서버에 Firebase 서비스 계정이 설정되지 않은 환경(로컬·테스트)에서는 푸시 대신 로그만 남깁니다.

### 9.1 이벤트

| 이벤트 | type | 수신자 | 제목 / 본문 |
|---|---|---|---|
| 새 APP 미션 생성 | `NEW_APP_MISSION` | 룸 전체 | "오늘의 미션이 도착했어요" / 미션 내용 |
| 멤버 미션 생성 (대상 미지정) | `NEW_MEMBER_MISSION` | 룸 전체 (작성자 제외) | "{닉네임}님이 새 미션을 만들었어요" / 미션 내용 |
| 멤버 미션 생성 (대상 지정) | `NEW_MEMBER_MISSION` | 지정된 멤버만 | "{닉네임}님이 미션을 보냈어요" / 미션 내용 |
| 인증 제출 | `PROOF_SUBMITTED` | 승인자 (MEMBER 미션: 생성자 · APP 미션: 제출자 제외 룸 전체) | "{닉네임}님의 인증을 확인해 주세요" / 미션 내용 |
| 인증 승인 확정 | `PROOF_APPROVED` | 제출자 | "미션 완료! 보상이 지급됐어요" / "{미션 내용} · +{코인}코인" |
| 인증 거절 확정 | `PROOF_REJECTED` | 제출자 | "인증이 반려됐어요" / 미션 내용 |

**영어 (v0.23)**: 받는 사람의 언어(3.8)가 `en` 이면 제목은 순서대로 "Today's mission is here", "{nickname} created a new mission", "{nickname} sent you a mission", "Please review {nickname}'s proof", "Mission complete! You earned a reward", "Your proof was rejected" 이고, 승인 본문은 "{mission} · +{coins} coins" 입니다. 미션 내용은 오늘의 미션이면 영어 문구, 멤버가 쓴 미션이면 쓴 그대로입니다.

푸시 `data` 에는 `type` 과 이동 대상 ID(`roomId`, `missionId`, `proofId`, 있는 것만)가 문자열로 들어갑니다. 앱은 이 값으로 알림 클릭 시 화면을 엽니다.

### 9.2 API

| 메서드 | 경로 | 설명 | 인증 |
|---|---|---|---|
| GET | `/notifications` | 내 알림 목록 (최신순) | 🔒 |
| GET | `/notifications/unread-count` | 안 읽은 알림 수 (배지) | 🔒 |
| PATCH | `/notifications/{notificationId}/read` | 1건 읽음 | 🔒 |
| POST | `/notifications/read-all` | 모두 읽음 | 🔒 |

#### 목록 `GET /notifications?unreadOnly=false&page=0&size=20`

```json
{
  "content": [
    {
      "notificationId": 12,
      "type": "PROOF_SUBMITTED",
      "title": "민수님의 인증을 확인해 주세요",
      "body": "아침 7시 기상 인증",
      "roomId": 3, "missionId": 41, "proofId": 88,
      "isRead": false,
      "createdAt": "2026-11-18T03:20:00Z"
    }
  ],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`roomId` / `missionId` / `proofId` 는 이벤트에 따라 일부만 채워집니다. 대상 룸·미션이 이미 삭제됐을 수 있으니 이동 전 404 를 처리하세요.

#### 안 읽은 수 `GET /notifications/unread-count` → `{ "unreadCount": 3 }`

#### 읽음 `PATCH /notifications/{id}/read` → `204`. 남의 알림이면 `404 NOTIFICATION_NOT_FOUND`.

#### 모두 읽음 `POST /notifications/read-all` → `204`

### 9.3 FCM 토큰

`PUT /users/me/fcm-token` (3.4) 으로 등록합니다. 토큰이 없으면 알림함에만 쌓이고 푸시는 생략됩니다.
FCM 이 "등록 해제됨/잘못된 토큰"으로 응답한 토큰은 서버가 자동으로 지웁니다. 앱은 토큰이 바뀔 때마다 다시 등록하세요.
탈퇴 시 토큰은 삭제되고, 알림 행은 사용자와 함께 삭제됩니다(ON DELETE CASCADE).

---

## 10. 도메인 모델 요약

```
users ──< room_members >── rooms ──< missions ──< proofs ──< proof_votes
  │                          │          │           └──< proof_reactions
  │                          │          └── mission_templates (APP 미션 풀)
  ├──< user_items >── items ─┤
  ├──< coin_transactions     └──< room_decorations
  └──< refresh_tokens
```

| 테이블 | 주요 컬럼 | 비고 |
|---|---|---|
| user_auth_providers | id, user_id, provider(GOOGLE/KAKAO), provider_user_id, created_at | uq (provider, provider_user_id) |
| users | id, email(uq, nullable), password_hash(nullable), nickname(uq), gender(nullable), coins, avatar_hair/eyes/skin/top/bottom/shoes/hat, streak_current, streak_longest, last_streak_date, fcm_token, deleted_at, created_at | 탈퇴 시 익명화 보존 |
| refresh_tokens | id, user_id, token_hash, expires_at | 로그아웃 시 삭제 |
| password_reset_codes | id, user_id, code_hash, expires_at, sent_at, attempts | uq (user_id), 코드 원문 미저장 |
| rooms | id, name, description, is_public, invite_code(uq), owner_id, max_members, thumbnail_url, view_count, created_at | |
| room_members | room_id, user_id, role(OWNER/MEMBER), joined_at | PK (room_id, user_id) |
| mission_templates | id, content, reward_coins, active | APP 미션 풀, 시드 데이터 |
| missions | id, room_id, type(APP/MEMBER), template_id, content, reward_type(COIN), reward_coins, created_by, assignee_id, date, due_at, created_at | uq (room_id, date) where type=APP |
| proofs | id, mission_id, user_id, media_url, thumbnail_url, media_type, text, status(PENDING/APPROVED/REJECTED/EXPIRED), finalized_at, created_at | uq (mission_id, user_id) where status in (PENDING, APPROVED) |
| proof_votes | proof_id, voter_id, vote(APPROVE/REJECT), created_at | PK (proof_id, voter_id) |
| proof_reactions | proof_id, user_id, emoji | PK (proof_id, user_id, emoji) |
| proof_views | proof_id, user_id, viewed_at | 스토리 읽음 표시 |
| items | id, name, type(AVATAR/FURNITURE), category, price, image_url, model_url, is_default, active, code(uq, nullable), gender(nullable) | 시드 데이터 |
| user_items | id, user_id, item_id, acquired_by(SHOP/DEFAULT), acquired_at | uq (user_id, item_id) |
| coin_transactions | id, user_id, amount, balance_after, reason(MISSION_REWARD/STREAK_BONUS/PURCHASE), ref_id, created_at | |
| room_decorations | id, room_id, item_id, owner_id, x, y, z, rotation | background는 rooms.background_item_id |
| user_rooms | user_id(pk), background_item_id, thumbnail_url, updated_at | 개인 방. 저장한 적이 없으면 행 없음 |
| user_decorations | id, user_id, item_id, x, y, z, rotation | 개인 방 배치 |
| notifications | id, user_id, type, title, body, ref_type, ref_id, read_at, created_at | 후순위 |

---

## 11. MVP 우선순위

제안서 기준 순서이며, 각 단계가 끝날 때마다 데모 가능한 상태를 유지합니다.

| 순서 | 범위 | 브랜치 | 목표 주차 |
|---|---|---|---|
| 0 | 프로젝트 골격, DB 연결, 공통 응답/에러 처리 | `chore/project-setup` | 11월 2주 |
| 1 | 인증, 사용자 (2, 3장) | `feat/auth` | 11월 2주 |
| 2 | 룸 (4장) | `feat/room` | 11월 3주 |
| 3 | 미션 + 인증 제출 + 승인/보상 지급 (5, 6장) | `feat/mission`, `feat/proof` | 11월 3~4주 |
| 4 | 상점, 보유 아이템 (7장) | `feat/reward` | 12월 1주 |
| 5 | 데코 (8장) | `feat/decor` | 12월 1주 |
| 6 | 알림 (9장), 배포 | `feat/notification`, `chore/deploy` | 12월 1~2주 |

---

## 12. 미결정 사항

본문의 † 표시는 기획(Manyfast)에서 아직 질문 상태인 값입니다. 구현은 아래 **기본안**으로 진행하며, 기획이 다른 안을 고르면 값만 바꿉니다.

| # | 항목 | 기본안 (구현값) | 대안 | 관련 |
|---|---|---|---|---|
| 1 | 닉네임 길이 | 2~12자 | 2~20자 | 2.1, 3.2 |
| 2 | 룸 이름·설명 길이 | 2~20자 · 100자 | 2~30자 · 200자 | 4.3 |
| 3 | 룸 최대 인원 | 2~30명, 기본 10 | 2~50명, 기본 20 | 4.3 |
| 4 | `isHot` 기준 | 조회수 상위 3개(조회수 0 제외) | 상위 10% | 4.1 |
| 5 | maxMembers를 현재 인원보다 작게 수정 | 거부(409) | 기존 멤버 유지, 신규만 차단 | 4.5 |
| 6 | 방장 나가기 | 위임 후 허용 | 삭제 후 허용 / 계속 차단 | 4.9 |
| 7 | 룸 삭제 시 지급된 보상 | 보상 이력은 보존, 룸 데이터만 삭제 | 연쇄 삭제 | 4.6 |
| 8 | APP 미션 템플릿 중복 제외 | 최근 14일 | 7일 / 제외 안 함 | 5 |
| 9 | 제외 후 남는 템플릿 없음 | 전체에서 재선정 | 그날 미션 없음 | 5 |
| 10 | 멤버 미션 코인 범위 | 10~500, 10단위 | 10~100 | 5.3 |
| 11 | 멤버 미션 내용 길이·기본 마감 | 2~100자 · 7일 | 2~200자 · 1일 | 5.3 |
| 12 | 인증 있는 멤버 미션 삭제 | 금지(409) | 기록과 함께 삭제 | 5.6 |
| 13 | 목록 페이지 크기 | 기본 20, 최대 100 | 최대 50 | 1.6 |
| 14 | 사진 용량·인증 문구 길이 | 10MB · 300자 | 5MB · 500자 | 6.1, 6.2 |
| 15 | 승인 확정 표 수 | `ceil((멤버 수 - 1) / 2)` | 제출자 외 멤버 과반 | 6 |
| 16 | 1인 룸 인증 | 제출 즉시 자동 승인 | 승인 보류 | 6 |
| 17 | 미확정 인증 만료 | 마감 후 24시간 | 마감 즉시 | 6 |
| 18 | 확정 전 투표 변경 | 허용 | 금지 | 6.4 |
| 19 | 승인 대기 목록에 본인 인증 | 제외 | 포함(투표만 차단) | 6.7 |
| 20 | 인증 삭제 불가 에러 | 타인 403 / 확정 409 구분 | 403 단일 | 6.8 |
| 21 | 리액션 이모지 | 5종 화이트리스트 | 제한 없음 | 6.5 |
| 22 | APP 미션 코인 액수 | 템플릿별, 기본 50 | 일괄 30 / 일괄 100 | 5, 7 |
| 23 | 연속 달성 보너스 | 7일마다 +100 | 3일마다 +30 / 없음 | 7 |
| 24 | 영상 5초 검증 위치 | 클라이언트(서버는 용량 10MB) | 서버에서 길이 검사 | 6.1 |
| 25 | 대상 미지정 멤버 미션의 제출 가능자 | 생성자 제외 전원 | 생성자 포함 전원 | 5.3 |
| 26 | 같은 이메일의 기존 계정이 있을 때 소셜 로그인 | 별도 계정 생성(이메일 비움) | 자동 연결 / 로그인 거부 후 안내 | 2.5 |

---

## 13. 신고 · 차단 (Moderation)

스토어의 사용자 제작 콘텐츠 정책에 필요한 기능입니다. 앱에서는 인증 상세·피드, 멤버 프로필, 룸 화면의 더보기 메뉴에 "신고"와 "차단"을 두면 됩니다.

| 메서드 | 경로 | 설명 |
|---|---|---|
| POST | `/reports` | 신고 |
| GET | `/users/me/blocks` | 내가 차단한 사용자 목록 |
| PUT | `/users/me/blocks/{userId}` | 차단 |
| DELETE | `/users/me/blocks/{userId}` | 차단 해제 |

### 13.1 신고 `POST /reports` 🔒 (v0.21)

```json
{ "targetType": "PROOF", "targetId": 55, "reason": "SEXUAL", "detail": "설명 (선택, 500자 이하)" }
```

| 필드 | 값 |
|---|---|
| `targetType` | `PROOF`(인증) · `USER`(사용자) · `ROOM`(룸) · `MISSION`(멤버가 만든 미션) |
| `reason` | `SPAM`(스팸·광고) · `SEXUAL`(음란물) · `VIOLENCE`(폭력) · `HARASSMENT`(괴롭힘) · `HATE`(혐오) · `ILLEGAL`(불법) · `PRIVACY`(개인정보·초상권 침해) · `OTHER`(기타) |

응답 `201`:

```json
{ "reportId": 3, "targetType": "PROOF", "targetId": 55, "reason": "SEXUAL", "createdAt": "2026-12-01T12:00:00Z" }
```

- **볼 수 있는 대상만 신고할 수 있습니다.** 인증·미션은 그 룸의 멤버, 룸은 공개 룸이거나 멤버일 때. 아니면 `403 FORBIDDEN`.
- 자기 자신, 자기가 올린 인증, 자기가 만든 미션, 자기가 방장인 룸은 `409 CANNOT_REPORT_SELF`.
- 없는 대상은 `404`(`PROOF_NOT_FOUND` · `MISSION_NOT_FOUND` · `ROOM_NOT_FOUND` · `USER_NOT_FOUND`). 탈퇴한 사용자도 `USER_NOT_FOUND`.
- **같은 대상을 다시 신고하면 처음 신고를 그대로 돌려줍니다**(`201`, 같은 `reportId`, 사유는 처음 것). 버튼을 여러 번 눌러도 한 건입니다.
- 신고한 **인증**은 그 즉시 신고한 사람의 피드(6.6)와 승인 대기 목록(6.7)에서 빠집니다. 다른 멤버에게는 그대로 보입니다. 사용자·룸·미션 신고는 화면에 변화가 없으니, 사용자를 안 보려면 차단을 함께 쓰세요.
- 신고는 운영자에게 메일로 전달되고(`MODERATION_NOTIFY_EMAIL`), 운영자가 확인한 뒤 삭제·계정 조치를 합니다. 자동으로 지워지지는 않습니다. 처리 결과는 앱에 알리지 않습니다.
- 신고 목록 조회·취소 API 는 없습니다.

### 13.2 차단 `PUT` · `DELETE /users/me/blocks/{userId}` 🔒 (v0.21)

둘 다 본문 없이 `204`. 이미 차단한 사용자를 다시 차단하거나, 차단한 적 없는 사용자를 해제해도 `204` 입니다.

- 자기 자신은 `409 CANNOT_BLOCK_SELF`, 없는(또는 탈퇴한) 사용자를 차단하면 `404 USER_NOT_FOUND`.
- 차단하면 **차단한 사람에게만** 다음이 적용됩니다:
  - 상대의 인증이 피드(6.6)와 승인 대기 목록(6.7), `pendingProofCount`(4.2)에서 빠집니다. 해제하면 다시 보입니다.
  - 상대가 인증을 올렸을 때 오는 알림(`PROOF_SUBMITTED`)과 푸시가 오지 않습니다.
  - 상대가 **나를 지정해 미션을 보낼 수 없습니다**(5.3): 상대에게 `403 CANNOT_SEND_MISSION` "이 멤버에게는 미션을 보낼 수 없습니다." 가 갑니다. 차단이라는 말은 없지만 상대가 짐작할 수는 있습니다. 앱은 이 문구를 그대로 보여 주면 됩니다.
  - 상대가 룸 전체 미션을 만들었을 때 오는 알림(`NEW_MEMBER_MISSION`)과 푸시가 오지 않습니다. 미션 자체는 룸의 것이라 미션 목록에는 보입니다.
- **적용되지 않는 것** (v0.21): 멤버 목록과 프로필, 미션 목록, 룸 꾸미기에는 상대가 그대로 보입니다. 인증 상세(6.3)는 주소를 알면 열립니다. 같은 룸에서 내보내려면 방장의 멤버 내보내기(4.12)를 쓰세요.
- 상대에게는 차단 사실을 알리지 않고, 상대 화면은 달라지지 않습니다.
- 멤버 미션의 승인자(미션을 만든 사람)가 제출자를 차단하면 그 인증은 승인 대기에 나오지 않아 마감 후 만료됩니다.
- 탈퇴하면 내가 건 차단과 나를 향한 차단이 모두 지워집니다.

### 13.3 차단 목록 `GET /users/me/blocks` 🔒 (v0.21)

최근에 차단한 순서. 페이지네이션 없음.

```json
[
  { "userId": 7, "nickname": "상대", "avatar": { "...": "..." }, "blockedAt": "2026-12-01T12:00:00Z" }
]
```

---

## 변경 이력

| 버전 | 날짜 | 내용 |
|---|---|---|
| v0.24 | 2026-12-03 | 비밀번호 재설정 메일(2.6)을 `Accept-Language: en` 또는 저장된 언어가 en 이면 영어로 보냄 |
| v0.23 | 2026-12-03 | 앱 언어 저장 `PUT /users/me/language`(3.8), 3.1 응답에 `language`. 푸시·알림 목록 글을 받는 사람의 언어(ko/en)로 만듦. users.language(V19) |
| v0.22 | 2026-12-03 | 언어(1.8): `Accept-Language: en` 이면 상품 이름(`name`)과 오늘의 미션 내용(`content`)을 영어로 줌. 영어 문구가 없으면 한국어. items.name_en, mission_templates.content_en, missions.content_en(V18) |
| v0.21 | 2026-12-01 | 신고·차단 13장 신설: `POST /reports`(인증·사용자·룸·미션, 운영자 메일 알림), `PUT`·`DELETE /users/me/blocks/{userId}`, `GET /users/me/blocks`. 신고한 인증과 차단한 사용자의 인증은 피드(6.6)·승인 대기(6.7)·`pendingProofCount` 에서 빠지고 제출 알림도 오지 않음. `CANNOT_REPORT_SELF`·`CANNOT_BLOCK_SELF`, 신고 횟수 제한(1.7), reports·user_blocks(V17). 나를 차단한 멤버에게 미션 지정 불가(`CANNOT_SEND_MISSION` 403), 룸 전체 미션 알림 제외. **회원 탈퇴 시 올린 인증과 파일을 모두 삭제**(3.6), 받은 알림 삭제, 성별 비움. 인증 삭제(6.8) 때 파일도 삭제 |
| v0.20 | 2026-12-01 | 기본 빈 방 그림: 사진이 없는 방의 `thumbnailUrl`(그룹 방 목록·상세·꾸미기 조회, 개인 방)과 공개 프로필의 `roomThumbnailUrl` 이 `null` 대신 기본 그림 주소(`…/rooms/default/room_empty_v1.png`)로 옴. 기존 방에도 바로 적용. 업로드·삭제 규칙은 그대로이고 기본 주소를 되돌려 보내면 "사진 없음"으로 처리 |
| v0.19 | 2026-12-01 | 개인 방: `GET`·`PUT /users/me/decorations`, `GET /users/me/decorations/available`, `GET /users/{userId}/decorations` 신설(8.4~8.7). 내가 가진 가구만 종류마다 하나씩(`ITEM_NOT_OWNED` 403). 방 사진은 `ROOM_THUMBNAIL` 그대로. 공개 프로필(3.3)에 `roomThumbnailUrl` 추가. 회원 탈퇴 시 개인 방과 방 사진 삭제. 그룹 방 사진도 개인 방이 쓰는 주소는 거절 |
| v0.18 | 2026-11-30 | 공개 룸 둘러보기: 꾸미기 조회(8.1)를 공개 룸에 한해 비멤버에게도 허용(기존 403 → 200). 비공개 룸은 그대로 멤버만. 저장(8.2)·배치 가능한 가구(8.3)는 변경 없음 |
| v0.17 | 2026-11-29 | 룸 대표 사진: 꾸미기 저장(8.2)에 `thumbnailUrl` 추가(생략=유지, null=없음). `POST /uploads`(purpose=ROOM_THUMBNAIL)로 올린 주소만 허용. 사진이 바뀌거나 룸이 삭제되면 옛 파일 삭제. 4.4 상세와 8.1 응답에 `thumbnailUrl` 추가(4.1·4.2 목록에는 원래 있었고 이제 값이 채워짐) |
| v0.16 | 2026-11-28 | 조회수 집계 방식 변경: 룸 상세(4.4)는 더 이상 `viewCount` 를 올리지 않음. 조회 기록 API `POST /rooms/{roomId}/view`(4.14) 신설, 이 호출로만 +1. 정렬·`isHot` 규칙은 v0.15 와 같음 |
| v0.15 | 2026-11-28 | 공개 룸 인기순을 조회수 기준으로 변경: 룸 목록·상세 응답에 `viewCount` 추가, 상세 조회마다 1 증가, 기본 정렬 `viewCount` 내림차순, `isHot` 은 조회수 상위 3개(0 제외). 기존 인기 점수(멤버 수 + 최근 7일 인증 수×2)는 폐지. `sort=memberCount` 는 문서에서 제외(구현된 적 없음) |
| v0.14 | 2026-11-25 | 2차 점검 반영(데이터): 사용자·룸 행을 바뀐 컬럼만 갱신(프로필 수정이 동시에 지급된 코인을 덮어쓰던 문제), `/shop/items/batch` 는 중복 제거 후 100개 제한, 꾸미기 저장에서 생략한 항목 유지, 업로드 EXIF 방향 반영(썸네일·width/height)·투명 PNG 썸네일 흰 배경, 영상 10MB·스트림 저장 |
| v0.13 | 2026-11-25 | 2차 점검 반영(동작): 투표는 방금 던진 표의 방향으로만 확정(멤버 감소로 기준이 줄었을 때 거절 표가 승인으로 확정되던 문제), 인증 조회·리액션 중복 요청 무해화, 미션 목록 정렬(마감·전체는 최근순), 거절·만료 인증만 있는 미션 수정·삭제 허용, 멤버 미션 마감 30일 상한, 룸 이름·미션 내용 공백 검사 |
| v0.12 | 2026-11-25 | 2차 점검 반영(보안): 필터·시큐리티가 내는 401/403/429 에도 `timestamp` 포함, 클라이언트 `Forwarded` 헤더로 IP 제한을 우회하던 문제 수정, 가입 한도 300/10분, 비밀번호 재설정 계정별 시간당 한도(코드 5개·오답 10번), 재설정 성공 시 로그인 잠금 해제, 운영에서 `UPLOAD_TYPE=s3` 강제 |
| v0.11 | 2026-11-24 | 요청 횟수 제한 1.7: 로그인·가입·비밀번호 찾기·재발급·업로드 IP별 한도, 계정별 로그인 실패 10번/10분, `TOO_MANY_REQUESTS`(429) |
| v0.10 | 2026-11-24 | 계정 규칙: 이메일 대소문자·앞뒤 공백 무시(소문자로 저장), 비밀번호 UTF-8 72바이트 제한(한글 24자), `탈퇴회원`으로 시작하는 닉네임 금지·닉네임 앞뒤 공백 제거, 공개 경로는 만료된 Authorization 헤더가 있어도 처리 |
| v0.9 | 2026-11-24 | 비밀번호 재설정: 5번 틀리면 코드를 지우지 않고 잠그며 15분간 새 코드 발급 제한(무한 추측 차단) |
| v0.8 | 2026-11-24 | 푸시 토큰 정리: 토큰 등록 시 같은 토큰을 다른 계정에서 해제(계정 전환), 로그아웃·비밀번호 재설정 완료 시 토큰 해제, `DELETE /users/me/fcm-token` 추가 |
| v0.7 | 2026-11-24 | 아이템 `thumbnailUrl` 추가(상점용 512×512 썸네일). 가구 51종은 `{code}_thumb.png`, 아바타는 `imageUrl`과 같은 주소. `imageUrl`은 그대로 |
| v0.6 | 2026-11-24 | 방 꾸미기 실제 에셋: 16×16 방(`room_16x16`, FLOOR, 기본 지급) + 가구 50종으로 교체(`code` = 에셋 ID, S3 `items/furniture/{code}/`, 방향별 PNG 파일명 규칙), 꾸미기 응답 `item`·`background`에 `code` 추가, 16칸 좌표 규칙, 임시 가구 8종 회수·환불 |
| v0.5 | 2026-11-23 | 비밀번호 찾기 2.6~2.8 추가: 이메일 인증 코드(6자리, 10분, 5회) 요청·확인·새 비밀번호 설정, `INVALID_RESET_CODE`·`MAIL_UNAVAILABLE`, password_reset_codes |
| v0.4 | 2026-11-20 | 아바타 성별(체형): 가입 `gender`, 3.7 성별 확정(1회), 프로필·로그인 응답에 `gender`, 체형별 기본 한 벌 지급. 실제 GLB 에셋 111종으로 아이템 교체(`code`, `gender`, S3 주소, 썸네일), 상점 체형 필터, 7.1.1 여러 아이템 조회, `ITEM_GENDER_MISMATCH`·`GENDER_ALREADY_SET`, 임시 아바타 아이템 환불(`REFUND`). 3.1 `hasPassword` |
| v0.1 | 2026-11-05 | 초안 작성 |
| v0.1.1 | 2026-11-08 | 공개 룸 목록 기본 정렬을 인기 점수로 변경, 점수 계산 규칙 추가 (4.1) |
| v0.3.2 | 2026-11-16 | 소셜 로그인 2.5 추가(Google·Kakao ID 토큰 검증, user_auth_providers), 소셜 전용 계정 규칙, 미결정 #26 |
| v0.3 | 2026-11-16 | 프론트 계획(11/16)과 합의: MEMBER 미션 승인자를 생성자로, 대상 멤버 지정(assigneeUserId), APP 미션 보상을 코인으로 통일, 연속 달성 보너스, 영상 5초·10MB, 아바타 7슬롯(hair/eyes/skin/top/bottom/shoes/hat)과 아이템 카테고리·GLB modelUrl·기본 아이템, 구매 중복 방지, 가구 rotation, 미결정 #22~25 |
| v0.2 | 2026-11-08 | Manyfast 기능명세와 동기화: 토큰 유효기간 30분/7일, 비밀번호 변경·회원 탈퇴(3.5~3.6), 멤버 내보내기·방장 위임(4.12~4.13), 초대코드 재발급 무효화, 룸 수정 인원 제한, 인증 삭제 상세(6.8), 영상·리액션 후순위 표기, 미결정 사항 12장 신설 |
