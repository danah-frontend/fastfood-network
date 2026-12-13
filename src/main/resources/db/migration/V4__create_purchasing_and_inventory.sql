CREATE TABLE inventory_products (
    code varchar(40) PRIMARY KEY,
    name varchar(120) NOT NULL,
    reorder_point numeric(14, 3) NOT NULL CHECK (reorder_point > 0),
    revision bigint NOT NULL DEFAULT 0,
    critical boolean NOT NULL DEFAULT true
);

INSERT INTO inventory_products (code, name, reorder_point) VALUES
    ('beef', 'Говядина', 2.000),
    ('potato', 'Картофель', 3.000),
    ('tomato', 'Томаты', 1.000);

CREATE TABLE supply_orders (
    id uuid PRIMARY KEY,
    supplier varchar(120) NOT NULL,
    status varchar(24) NOT NULL CHECK (status IN (
        'DRAFT', 'SENT', 'CONFIRMED', 'SUPPLIER_REJECTED', 'DISPATCHED', 'ARRIVED',
        'CHECKED', 'ACCEPTED', 'RETURN_REQUESTED', 'RETURNED')),
    inspection_passed boolean,
    created_at timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE TABLE supply_order_lines (
    id uuid PRIMARY KEY,
    supply_id uuid NOT NULL REFERENCES supply_orders (id),
    line_number integer NOT NULL CHECK (line_number > 0),
    product_code varchar(40) NOT NULL,
    quantity numeric(14, 3) NOT NULL CHECK (quantity > 0),
    expires_on date,
    UNIQUE (supply_id, line_number)
);

CREATE TABLE simulated_supplier_requests (
    order_id uuid PRIMARY KEY REFERENCES supply_orders (id),
    sent_at timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE TABLE inventory_batches (
    id uuid PRIMARY KEY,
    source_line_id uuid NOT NULL UNIQUE,
    product_code varchar(40) NOT NULL REFERENCES inventory_products (code),
    expires_on date NOT NULL,
    quantity numeric(14, 3) NOT NULL CHECK (quantity >= 0)
);

CREATE INDEX inventory_batches_product_expiry_idx
    ON inventory_batches (product_code, expires_on, id);

CREATE TABLE inventory_movements (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id uuid NOT NULL REFERENCES inventory_batches (id),
    kind varchar(12) NOT NULL CHECK (kind IN ('RECEIVED', 'CONSUMED', 'EXPIRED', 'ADJUSTED')),
    quantity_delta numeric(14, 3) NOT NULL CHECK (quantity_delta <> 0),
    recorded_at timestamptz NOT NULL DEFAULT current_timestamp
);

CREATE TABLE inventory_stocktakes (
    id uuid PRIMARY KEY,
    product_code varchar(40) NOT NULL REFERENCES inventory_products (code),
    stock_revision bigint NOT NULL,
    taken_at timestamptz NOT NULL DEFAULT current_timestamp,
    applied_at timestamptz
);

CREATE TABLE inventory_stocktake_lines (
    stocktake_id uuid NOT NULL REFERENCES inventory_stocktakes (id),
    batch_id uuid NOT NULL REFERENCES inventory_batches (id),
    expected_quantity numeric(14, 3) NOT NULL CHECK (expected_quantity >= 0),
    counted_quantity numeric(14, 3) NOT NULL CHECK (counted_quantity >= 0),
    PRIMARY KEY (stocktake_id, batch_id)
);

CREATE TABLE inventory_critical_stock_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_code varchar(40) NOT NULL REFERENCES inventory_products (code),
    available_quantity numeric NOT NULL CHECK (available_quantity >= 0),
    recorded_at timestamptz NOT NULL DEFAULT current_timestamp
);
