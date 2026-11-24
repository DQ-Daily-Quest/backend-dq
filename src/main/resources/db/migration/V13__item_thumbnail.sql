-- V13: 상점용 썸네일 (api.md 7.1 v0.7)
--  - items.thumbnail_url: 512×512 투명 PNG. 상점 카드에 쓴다.
--  - 가구의 image_url 은 방에 놓는 0° 그림이고 앱이 방향별 파일명(_r090 등)을 만드는 기준이라 바꾸지 않는다.
--  - 가구 썸네일은 같은 폴더의 {code}_thumb.png. 아바타는 image_url 이 이미 512×512 썸네일이라 같은 주소를 넣는다.

ALTER TABLE items ADD COLUMN thumbnail_url VARCHAR(512);

UPDATE items SET thumbnail_url = regexp_replace(image_url, '\.png$', '_thumb.png')
WHERE type = 'FURNITURE' AND active = TRUE AND code IS NOT NULL;

UPDATE items SET thumbnail_url = image_url
WHERE type = 'AVATAR' AND active = TRUE AND code IS NOT NULL;
