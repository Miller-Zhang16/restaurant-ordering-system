-- 营销：优惠券与积分抵扣
CREATE TABLE IF NOT EXISTS coupon (
    id integer PRIMARY KEY AUTOINCREMENT,
    code varchar(32) NOT NULL,
    name varchar(64) NOT NULL,
    type varchar(16) NOT NULL,
    value numeric(19, 2) NOT NULL,
    min_amount numeric(19, 2) NOT NULL DEFAULT 0,
    start_at timestamp,
    end_at timestamp,
    total_quantity integer NOT NULL DEFAULT 0,
    used_quantity integer NOT NULL DEFAULT 0,
    enabled boolean NOT NULL DEFAULT 1,
    created_at timestamp NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_coupon_code ON coupon (code);

-- 订单新增原价、优惠金额、券码与使用积分；amount 仍表示实付金额
ALTER TABLE orders ADD COLUMN original_amount numeric(19, 2);
ALTER TABLE orders ADD COLUMN discount_amount numeric(19, 2) NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN coupon_code varchar(32);
ALTER TABLE orders ADD COLUMN points_used integer NOT NULL DEFAULT 0;

UPDATE orders SET original_amount = amount WHERE original_amount IS NULL;
