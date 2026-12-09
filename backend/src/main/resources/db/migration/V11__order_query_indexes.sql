-- 性能：为订单列表、KDS、报表等高频查询补充索引
CREATE INDEX IF NOT EXISTS idx_orders_created_at ON orders (created_at);
CREATE INDEX IF NOT EXISTS idx_orders_status_created_at ON orders (status, created_at);
CREATE INDEX IF NOT EXISTS idx_orders_table_status ON orders (table_no, status);
CREATE INDEX IF NOT EXISTS idx_orders_paid_created_at ON orders (paid, created_at);
CREATE INDEX IF NOT EXISTS idx_orders_payment_status ON orders (payment_status);
CREATE INDEX IF NOT EXISTS idx_coupon_enabled ON coupon (enabled);
