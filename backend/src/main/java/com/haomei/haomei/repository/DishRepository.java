package com.haomei.haomei.repository;

import com.haomei.haomei.entity.Dish;
import com.haomei.haomei.entity.DishCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DishRepository extends JpaRepository<Dish, Long> {
    List<Dish> findAllByAvailableTrue();
    List<Dish> findAllByAvailableTrueAndCategory(DishCategory category);
    boolean existsByName(String name);

    /** 库存预警：低于等于阈值的菜品，按库存升序 */
    List<Dish> findByStockIsNotNullAndStockLessThanEqualOrderByStockAsc(Integer threshold);

    /** 原子扣减库存：库存不足时返回 0，避免并发超卖 */
    @Modifying
    @Query("update Dish d set d.stock = d.stock - :qty where d.id = :id and d.stock >= :qty")
    int decrementStock(@Param("id") Long id, @Param("qty") int qty);

    /** 库存归零后自动沽清 */
    @Modifying
    @Query("update Dish d set d.available = false where d.id = :id and d.stock is not null and d.stock <= 0")
    int markSoldOutIfEmpty(@Param("id") Long id);

    /** 取消订单回补库存，仅对设置过库存的菜品生效 */
    @Modifying
    @Query("update Dish d set d.stock = d.stock + :qty, d.available = true "
            + "where d.id = :id and d.stock is not null")
    int incrementStock(@Param("id") Long id, @Param("qty") int qty);
}
