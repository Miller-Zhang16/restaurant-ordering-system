-- 排队叫号：顾客取号，后台叫号/入座/取消
CREATE TABLE IF NOT EXISTS queue_ticket (
    id integer PRIMARY KEY AUTOINCREMENT,
    ticket_no varchar(16) NOT NULL,
    name varchar(50),
    phone varchar(32),
    diners integer NOT NULL,
    status varchar(20) NOT NULL CHECK (status IN ('WAITING', 'CALLED', 'SEATED', 'CANCELLED')),
    created_at timestamp NOT NULL,
    called_at timestamp,
    seated_at timestamp,
    cancelled_at timestamp
);

CREATE INDEX IF NOT EXISTS idx_queue_ticket_status_created ON queue_ticket (status, created_at);
