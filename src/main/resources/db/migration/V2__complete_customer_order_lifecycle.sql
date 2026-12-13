ALTER TABLE customer_orders
    ADD CONSTRAINT customer_orders_status_check
    CHECK (status IN ('DRAFT', 'PLACED', 'COOKING', 'READY', 'COMPLETED', 'CANCELLED'));

ALTER TABLE customer_order_items
    ADD COLUMN line_id uuid NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN ready boolean NOT NULL DEFAULT false,
    ADD CONSTRAINT customer_order_items_line_id_unique UNIQUE (line_id);

CREATE TABLE customer_order_completions (
    order_id uuid PRIMARY KEY REFERENCES customer_orders (id),
    completed_at timestamptz NOT NULL,
    total_amount numeric NOT NULL CHECK (total_amount >= 0)
);
