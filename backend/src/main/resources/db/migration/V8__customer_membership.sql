-- 会员档案：按手机号唯一建档，累计消费与积分
CREATE TABLE IF NOT EXISTS customer (
    id integer PRIMARY KEY AUTOINCREMENT,
    name varchar(64),
    phone varchar(32) NOT NULL,
    points integer NOT NULL DEFAULT 0,
    total_spent numeric(19, 2) NOT NULL DEFAULT 0,
    order_count integer NOT NULL DEFAULT 0,
    first_order_at timestamp,
    last_order_at timestamp,
    created_at timestamp NOT NULL,
    updated_at timestamp NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_customer_phone ON customer (phone);

ALTER TABLE orders ADD COLUMN customer_phone varchar(32);
CREATE INDEX IF NOT EXISTS idx_orders_customer_phone ON orders (customer_phone);
