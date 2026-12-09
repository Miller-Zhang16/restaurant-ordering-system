package com.haomei.haomei.service;

import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.entity.OrderItem;
import com.haomei.haomei.repository.DishRepository;
import com.haomei.haomei.service.websocket.MenuUpdateMessage;
import com.haomei.haomei.service.websocket.RealtimeNotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜品库存：下单原子扣减、售罄自动沽清、取消回补。
 */
@Service
public class OrderInventoryService {

    private final DishRepository dishRepository;
    private final RealtimeNotificationService realtimeNotificationService;

    public OrderInventoryService(DishRepository dishRepository,
                                 RealtimeNotificationService realtimeNotificationService) {
        this.dishRepository = dishRepository;
        this.realtimeNotificationService = realtimeNotificationService;
    }

    /**
     * 按菜品聚合数量原子扣减库存；库存为 null 表示不限量，跳过。
     * 任一行扣减失败（库存不足）会抛出异常并回滚整单。
     */
    @Transactional
    public void deduct(Map<Long, Integer> qtyByDish, Map<Long, Dish> dishMap) {
        for (Map.Entry<Long, Integer> entry : qtyByDish.entrySet()) {
            Dish dish = dishMap.get(entry.getKey());
            if (dish == null || dish.getStock() == null) {
                continue;
            }
            int updated = dishRepository.decrementStock(dish.getId(), entry.getValue());
            if (updated == 0) {
                throw new IllegalArgumentException(
                        "菜品「" + dish.getName() + "」库存不足，请减少数量");
            }
            dishRepository.markSoldOutIfEmpty(dish.getId());
            broadcast(dish);
        }
    }

    /** 取消订单时按明细回补库存并恢复可售状态 */
    @Transactional
    public void restock(Order order) {
        Map<Long, Integer> qtyByDish = new LinkedHashMap<>();
        for (OrderItem item : order.getItems()) {
            qtyByDish.merge(item.getDishId(), item.getQuantity(), Integer::sum);
        }
        if (qtyByDish.isEmpty()) {
            return;
        }
        List<Dish> dishes = dishRepository.findAllById(qtyByDish.keySet());
        for (Dish dish : dishes) {
            int updated = dishRepository.incrementStock(dish.getId(), qtyByDish.getOrDefault(dish.getId(), 0));
            if (updated > 0) {
                broadcast(dish);
            }
        }
    }

    private void broadcast(Dish dish) {
        realtimeNotificationService.broadcastMenuUpdate(
                new MenuUpdateMessage("UPDATED", dish.getId(), dish.getName(), null));
    }
}
