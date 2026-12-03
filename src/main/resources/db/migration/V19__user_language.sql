-- V19: 사용자 언어 (ko | en). 푸시·알림 목록 글을 받는 사람의 언어로 만든다. 앱이 PUT /users/me/language 로 알려 준다.
ALTER TABLE users ADD COLUMN language VARCHAR(5) NOT NULL DEFAULT 'ko';
