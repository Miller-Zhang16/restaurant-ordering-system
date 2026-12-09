-- 订单标签与加急标记
ALTER TABLE orders ADD COLUMN tags varchar(255);
ALTER TABLE orders ADD COLUMN urgent boolean NOT NULL DEFAULT 0;
