WITH ranked_defaults AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY user_id
               ORDER BY created_at DESC, id DESC
           ) AS rn
    FROM cp_cards
    WHERE is_default = TRUE
      AND status = 'LINKED'
)
UPDATE cp_cards c
SET is_default = FALSE,
    updated_at = CURRENT_TIMESTAMP
FROM ranked_defaults r
WHERE c.id = r.id
  AND r.rn > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_cards_single_linked_default_per_user
    ON cp_cards (user_id)
    WHERE is_default = TRUE
      AND status = 'LINKED';
