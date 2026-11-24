-- V12: 방 꾸미기 실제 에셋 (api.md 7장, 8장 v0.6)
--  - 임시 가구 8종(V6 시드)은 내리고, 프론트가 만든 16×16 방 + 가구 50종으로 교체한다.
--  - code = 에셋 ID. 앱이 이 코드로 점유 칸·앵커 등 배치 정보를 찾는다.
--  - image_url 은 0° PNG. 90°/180°/270° 는 같은 폴더의 {code}_r090.png 등 파일명 규칙으로 찾는다.
--  - room_16x16 은 배경(FLOOR)이며 기본 지급(is_default)한다. 배경은 멤버가 보유한 WALL/FLOOR 여야 하기 때문이다.

-- 임시 가구를 코인으로 산 사용자는 전액 환불하고 내역을 남긴다.
WITH refunds AS (
    SELECT ui.user_id, SUM(i.price) AS amount
    FROM user_items ui JOIN items i ON i.id = ui.item_id
    WHERE i.type = 'FURNITURE' AND ui.acquired_by = 'SHOP' AND i.price > 0
    GROUP BY ui.user_id
), updated AS (
    UPDATE users u SET coins = u.coins + r.amount
    FROM refunds r WHERE u.id = r.user_id
    RETURNING u.id, u.coins, r.amount
)
INSERT INTO coin_transactions (user_id, amount, balance_after, reason, created_at)
SELECT id, amount, coins, 'REFUND', now() FROM updated;

-- 임시 가구 회수: 배치·배경·보유를 비우고 상점에서 내린다. (행은 남겨 과거 코인 내역의 ref_id 가 깨지지 않게 한다)
DELETE FROM room_decorations WHERE item_id IN (SELECT id FROM items WHERE type = 'FURNITURE');
UPDATE rooms SET background_item_id = NULL WHERE background_item_id IN (SELECT id FROM items WHERE type = 'FURNITURE');
DELETE FROM user_items WHERE item_id IN (SELECT id FROM items WHERE type = 'FURNITURE');
UPDATE items SET active = FALSE, is_default = FALSE WHERE type = 'FURNITURE';

-- 실제 에셋. 가구는 체형과 무관하므로 gender 는 null.
INSERT INTO items (name, type, category, price, image_url, model_url, is_default, code) VALUES
  ('기본 방', 'FURNITURE', 'FLOOR', 0, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/room_16x16/room_16x16.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/room_16x16/room_16x16.glb', TRUE, 'room_16x16'),
  ('오트밀 2인 소파', 'FURNITURE', 'CHAIR', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/sofa_oat/sofa_oat.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/sofa_oat/sofa_oat.glb', FALSE, 'sofa_oat'),
  ('세이지 라운지 체어', 'FURNITURE', 'CHAIR', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/armchair_sage/armchair_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/armchair_sage/armchair_sage.glb', FALSE, 'armchair_sage'),
  ('라운드 커피 테이블', 'FURNITURE', 'DESK', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coffee_table_oak/coffee_table_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coffee_table_oak/coffee_table_oak.glb', FALSE, 'coffee_table_oak'),
  ('오크 서랍 책상', 'FURNITURE', 'DESK', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/desk_oak/desk_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/desk_oak/desk_oak.glb', FALSE, 'desk_oak'),
  ('세이지 다이닝 체어', 'FURNITURE', 'CHAIR', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/chair_sage/chair_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/chair_sage/chair_sage.glb', FALSE, 'chair_sage'),
  ('라일락 침대', 'FURNITURE', 'BED', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bed_lilac/bed_lilac.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bed_lilac/bed_lilac.glb', FALSE, 'bed_lilac'),
  ('오크 책장', 'FURNITURE', 'STORAGE', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bookshelf_oak/bookshelf_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bookshelf_oak/bookshelf_oak.glb', FALSE, 'bookshelf_oak'),
  ('크림 수납장', 'FURNITURE', 'STORAGE', 250, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cabinet_cream/cabinet_cream.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cabinet_cream/cabinet_cream.glb', FALSE, 'cabinet_cream'),
  ('그린 리프 화분', 'FURNITURE', 'DECO', 100, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/plant_green/plant_green.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/plant_green/plant_green.glb', FALSE, 'plant_green'),
  ('우드 플로어 램프', 'FURNITURE', 'DECO', 120, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/floor_lamp/floor_lamp.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/floor_lamp/floor_lamp.glb', FALSE, 'floor_lamp'),
  ('오크 타원 식탁', 'FURNITURE', 'DESK', 280, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/dining_table_oval/dining_table_oval.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/dining_table_oval/dining_table_oval.glb', FALSE, 'dining_table_oval'),
  ('크림 양문 옷장', 'FURNITURE', 'STORAGE', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/wardrobe_cream/wardrobe_cream.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/wardrobe_cream/wardrobe_cream.glb', FALSE, 'wardrobe_cream'),
  ('시계 협탁', 'FURNITURE', 'STORAGE', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/nightstand_oak/nightstand_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/nightstand_oak/nightstand_oak.glb', FALSE, 'nightstand_oak'),
  ('오크 스탠딩 거울', 'FURNITURE', 'DECO', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/standing_mirror/standing_mirror.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/standing_mirror/standing_mirror.glb', FALSE, 'standing_mirror'),
  ('세이지 프린지 러그', 'FURNITURE', 'DECO', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/rug_sage/rug_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/rug_sage/rug_sage.glb', FALSE, 'rug_sage'),
  ('오크 TV 세트장', 'FURNITURE', 'STORAGE', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/tv_console_oak/tv_console_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/tv_console_oak/tv_console_oak.glb', FALSE, 'tv_console_oak'),
  ('민트 레트로 냉장고', 'FURNITURE', 'STORAGE', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/fridge_mint/fridge_mint.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/fridge_mint/fridge_mint.glb', FALSE, 'fridge_mint'),
  ('민트 싱크 수납대', 'FURNITURE', 'STORAGE', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/kitchen_counter_oak/kitchen_counter_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/kitchen_counter_oak/kitchen_counter_oak.glb', FALSE, 'kitchen_counter_oak'),
  ('쿠션 우드 벤치', 'FURNITURE', 'CHAIR', 220, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bench_oat/bench_oat.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bench_oat/bench_oat.glb', FALSE, 'bench_oat'),
  ('로즈 빈백', 'FURNITURE', 'CHAIR', 180, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/beanbag_rose/beanbag_rose.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/beanbag_rose/beanbag_rose.glb', FALSE, 'beanbag_rose'),
  ('에스프레소 커피바', 'FURNITURE', 'DESK', 350, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coffee_bar_oak/coffee_bar_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coffee_bar_oak/coffee_bar_oak.glb', FALSE, 'coffee_bar_oak'),
  ('베이커리 진열장', 'FURNITURE', 'STORAGE', 350, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bakery_display/bakery_display.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bakery_display/bakery_display.glb', FALSE, 'bakery_display'),
  ('세이지 바 스툴', 'FURNITURE', 'CHAIR', 120, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bar_stool_sage/bar_stool_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/bar_stool_sage/bar_stool_sage.glb', FALSE, 'bar_stool_sage'),
  ('우드 코트 행거', 'FURNITURE', 'DECO', 120, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coat_tree_oak/coat_tree_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/coat_tree_oak/coat_tree_oak.glb', FALSE, 'coat_tree_oak'),
  ('오크 미러 화장대', 'FURNITURE', 'DESK', 320, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/vanity_lilac/vanity_lilac.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/vanity_lilac/vanity_lilac.glb', FALSE, 'vanity_lilac'),
  ('크림 업라이트 피아노', 'FURNITURE', 'DECO', 450, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/piano_cream/piano_cream.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/piano_cream/piano_cream.glb', FALSE, 'piano_cream'),
  ('민트 아케이드 게임기', 'FURNITURE', 'DECO', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/arcade_mint/arcade_mint.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/arcade_mint/arcade_mint.glb', FALSE, 'arcade_mint'),
  ('세이지 티 트롤리', 'FURNITURE', 'DECO', 180, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/trolley_sage/trolley_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/trolley_sage/trolley_sage.glb', FALSE, 'trolley_sage'),
  ('우드 식물 선반', 'FURNITURE', 'DECO', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/plant_ladder_oak/plant_ladder_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/plant_ladder_oak/plant_ladder_oak.glb', FALSE, 'plant_ladder_oak'),
  ('세이지 3단 파티션', 'FURNITURE', 'DECO', 220, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/partition_sage/partition_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/partition_sage/partition_sage.glb', FALSE, 'partition_sage'),
  ('세이지 미니 당구대', 'FURNITURE', 'DECO', 450, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/pool_table_sage/pool_table_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/pool_table_sage/pool_table_sage.glb', FALSE, 'pool_table_sage'),
  ('오크 테이블 축구대', 'FURNITURE', 'DECO', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/foosball_oak/foosball_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/foosball_oak/foosball_oak.glb', FALSE, 'foosball_oak'),
  ('우드 다트 스탠드', 'FURNITURE', 'DECO', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/dart_stand_oak/dart_stand_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/dart_stand_oak/dart_stand_oak.glb', FALSE, 'dart_stand_oak'),
  ('로즈 레트로 주크박스', 'FURNITURE', 'DECO', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/jukebox_rose/jukebox_rose.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/jukebox_rose/jukebox_rose.glb', FALSE, 'jukebox_rose'),
  ('로즈 팝콘 카트', 'FURNITURE', 'DECO', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/popcorn_cart_rose/popcorn_cart_rose.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/popcorn_cart_rose/popcorn_cart_rose.glb', FALSE, 'popcorn_cart_rose'),
  ('우드 쿠션 캣타워', 'FURNITURE', 'DECO', 250, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cat_tree_oak/cat_tree_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cat_tree_oak/cat_tree_oak.glb', FALSE, 'cat_tree_oak'),
  ('세이지 흔들의자', 'FURNITURE', 'CHAIR', 220, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/rocking_chair_sage/rocking_chair_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/rocking_chair_sage/rocking_chair_sage.glb', FALSE, 'rocking_chair_sage'),
  ('오크 턴테이블 오디오장', 'FURNITURE', 'STORAGE', 320, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/audio_console_oak/audio_console_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/audio_console_oak/audio_console_oak.glb', FALSE, 'audio_console_oak'),
  ('민트 음료 자판기', 'FURNITURE', 'DECO', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/vending_machine_mint/vending_machine_mint.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/vending_machine_mint/vending_machine_mint.glb', FALSE, 'vending_machine_mint'),
  ('우드 패브릭 잡지꽂이', 'FURNITURE', 'STORAGE', 120, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/magazine_rack_oak/magazine_rack_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/magazine_rack_oak/magazine_rack_oak.glb', FALSE, 'magazine_rack_oak'),
  ('세이지 크리스마스 트리', 'FURNITURE', 'DECO', 300, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/christmas_tree_sage/christmas_tree_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/christmas_tree_sage/christmas_tree_sage.glb', FALSE, 'christmas_tree_sage'),
  ('크림 크리스마스 벽난로', 'FURNITURE', 'DECO', 400, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/fireplace_cream/fireplace_cream.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/fireplace_cream/fireplace_cream.glb', FALSE, 'fireplace_cream'),
  ('니트 모자 눈사람', 'FURNITURE', 'DECO', 200, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/snowman_sage/snowman_sage.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/snowman_sage/snowman_sage.glb', FALSE, 'snowman_sage'),
  ('오크 썰매 벤치', 'FURNITURE', 'CHAIR', 280, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/sleigh_bench_oak/sleigh_bench_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/sleigh_bench_oak/sleigh_bench_oak.glb', FALSE, 'sleigh_bench_oak'),
  ('리본 선물 진열대', 'FURNITURE', 'STORAGE', 220, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/gift_shelf_oak/gift_shelf_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/gift_shelf_oak/gift_shelf_oak.glb', FALSE, 'gift_shelf_oak'),
  ('크림 핫초코 카트', 'FURNITURE', 'DECO', 280, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cocoa_cart_cream/cocoa_cart_cream.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/cocoa_cart_cream/cocoa_cart_cream.glb', FALSE, 'cocoa_cart_cream'),
  ('홀리데이 리스 스탠드', 'FURNITURE', 'DECO', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/wreath_stand_oak/wreath_stand_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/wreath_stand_oak/wreath_stand_oak.glb', FALSE, 'wreath_stand_oak'),
  ('로즈 홀리데이 암체어', 'FURNITURE', 'CHAIR', 250, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/holiday_armchair_rose/holiday_armchair_rose.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/holiday_armchair_rose/holiday_armchair_rose.glb', FALSE, 'holiday_armchair_rose'),
  ('우드 겨울 랜턴', 'FURNITURE', 'DECO', 150, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/winter_lantern_oak/winter_lantern_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/winter_lantern_oak/winter_lantern_oak.glb', FALSE, 'winter_lantern_oak'),
  ('홀리데이 디너 테이블', 'FURNITURE', 'DESK', 320, 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/holiday_dining_oak/holiday_dining_oak.png', 'https://dq-uploads-prod.s3.ap-northeast-2.amazonaws.com/items/furniture/holiday_dining_oak/holiday_dining_oak.glb', FALSE, 'holiday_dining_oak');

-- 기존 사용자에게도 기본 방을 지급한다. (새 가입자는 가입 시 자동 지급)
INSERT INTO user_items (user_id, item_id, acquired_by, acquired_at)
SELECT u.id, i.id, 'DEFAULT', now()
FROM users u CROSS JOIN items i
WHERE i.code = 'room_16x16' AND u.deleted_at IS NULL;
