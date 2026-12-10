-- 发票信息：下单时可填写抬头与税号，随订单留存
ALTER TABLE orders ADD COLUMN invoice_title varchar(100);
ALTER TABLE orders ADD COLUMN invoice_tax_no varchar(50);
