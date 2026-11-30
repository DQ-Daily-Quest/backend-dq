-- V5: 미션 v0.3 — 대상 멤버 지정, APP 미션 보상을 코인으로 통일 (api.md 5장, 7장)

ALTER TABLE missions ADD COLUMN assignee_id BIGINT;
ALTER TABLE missions ADD CONSTRAINT fk_missions_assignee FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE SET NULL;
CREATE INDEX idx_missions_assignee ON missions (assignee_id);

ALTER TABLE mission_templates ADD COLUMN reward_coins INTEGER NOT NULL DEFAULT 50;
ALTER TABLE mission_templates DROP COLUMN reward_item_id;

-- 기존 APP 미션(ITEM 보상)을 코인 보상으로 전환
UPDATE missions SET reward_type = 'COIN', reward_coins = 50 WHERE type = 'APP';
ALTER TABLE missions DROP COLUMN reward_item_id;
