-- 订单退款、归档与门店小票设置
ALTER TABLE orders ADD COLUMN refunded_amount numeric(19, 2) NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN archived boolean NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN archived_at timestamp;

CREATE TABLE IF NOT EXISTS order_refund (
    id integer PRIMARY KEY AUTOINCREMENT,
    order_id bigint NOT NULL,
    amount numeric(19, 2) NOT NULL,
    reason varchar(255),
    operator varchar(255),
    created_at timestamp NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_order_refund_order_id ON order_refund (order_id);

CREATE TABLE IF NOT EXISTS store_settings (
    id integer PRIMARY KEY CHECK (id = 1),
    store_name varchar(255) NOT NULL,
    address varchar(255),
    phone varchar(255),
    footer_text varchar(255),
    show_items boolean NOT NULL DEFAULT 1,
    updated_at timestamp
);

INSERT OR IGNORE INTO store_settings (id, store_name, address, phone, footer_text, show_items, updated_at)
VALUES (1, '好美餐厅', '', '', '谢谢惠顾，欢迎再次光临', 1, CURRENT_TIMESTAMP);
