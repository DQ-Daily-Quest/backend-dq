-- V14: 이메일은 대소문자를 구분하지 않는다 (api.md 2.1 v0.10)
--  - 앱이 소문자로 바꿔 저장·조회하므로 기존 값도 맞춘다. 운영 데이터에는 대문자가 섞인 이메일이 없었다(2026-11-24 확인).
--  - 대소문자만 다른 중복이 있으면 uk 제약 위반으로 이 마이그레이션이 실패한다. 그때는 계정을 직접 정리한 뒤 다시 실행한다.

UPDATE users SET email = lower(btrim(email)) WHERE email IS NOT NULL AND email <> lower(btrim(email));
