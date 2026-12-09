-- 库存：为空表示不限量；下单扣减，售罄自动沽清，取消订单回补
ALTER TABLE dish ADD COLUMN stock integer;
