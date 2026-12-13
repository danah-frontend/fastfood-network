CREATE TABLE customer_orders (
    id uuid PRIMARY KEY,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE TABLE customer_order_items (
    order_id uuid NOT NULL REFERENCES customer_orders (id) ON DELETE CASCADE,
    line_number integer NOT NULL CHECK (line_number > 0),
    name varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    quantity integer NOT NULL CHECK (quantity > 0),
    unit_price numeric(12, 2) NOT NULL CHECK (unit_price >= 0),
    PRIMARY KEY (order_id, line_number)
);
