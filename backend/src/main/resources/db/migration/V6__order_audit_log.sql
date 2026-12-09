-- 订单操作审计日志：记录后台的状态变更、退款、标签、归档等操作
CREATE TABLE IF NOT EXISTS order_audit_log (
    id integer PRIMARY KEY AUTOINCREMENT,
    order_id bigint NOT NULL,
    action varchar(40) NOT NULL,
    detail varchar(500),
    operator varchar(255),
    created_at timestamp NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_order_audit_log_order_id ON order_audit_log (order_id);
