ALTER TABLE customer_order_completions ADD COLUMN exported_at timestamptz;

CREATE INDEX customer_order_completions_pending_idx
    ON customer_order_completions (completed_at, order_id)
    WHERE exported_at IS NULL;
