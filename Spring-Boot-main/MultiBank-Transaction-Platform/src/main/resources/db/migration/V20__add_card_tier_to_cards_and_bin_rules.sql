ALTER TABLE cp_cards
    ADD COLUMN IF NOT EXISTS card_tier VARCHAR(20) NOT NULL DEFAULT 'CLASSIC';

ALTER TABLE cp_bin_rules
    ADD COLUMN IF NOT EXISTS card_tier VARCHAR(20) NOT NULL DEFAULT 'CLASSIC';

UPDATE cp_cards
SET card_tier = 'CLASSIC'
WHERE card_tier IS NULL OR card_tier = '';

UPDATE cp_bin_rules
SET card_tier = 'CLASSIC'
WHERE card_tier IS NULL OR card_tier = '';

CREATE INDEX IF NOT EXISTS idx_cp_cards_user_tier
    ON cp_cards(user_id, card_tier);

CREATE INDEX IF NOT EXISTS idx_cp_bin_rules_tier_active_priority
    ON cp_bin_rules(card_tier, active, priority);
