-- 공개 룸 목록의 인기순을 조회수 기준으로 바꾼다 (api.md 4.1).
-- 룸 상세(GET /rooms/{roomId})를 열 때마다 1씩 오른다.
ALTER TABLE rooms ADD COLUMN view_count BIGINT NOT NULL DEFAULT 0;
