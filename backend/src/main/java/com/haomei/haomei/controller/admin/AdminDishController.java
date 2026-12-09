package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.DishAvailabilityRequest;
import com.haomei.haomei.dto.DishCreateRequest;
import com.haomei.haomei.dto.DishResponse;
import com.haomei.haomei.dto.DishUpdateRequest;
import com.haomei.haomei.service.DishService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/dishes")
public class AdminDishController {

    private final DishService dishService;

    public AdminDishController(DishService dishService) {
        this.dishService = dishService;
    }

    @GetMapping
    public List<DishResponse> listAll() {
        return dishService.listAll();
    }

    /** 库存预警：返回库存低于等于阈值的菜品 */
    @GetMapping("/low-stock")
    public List<DishResponse> lowStock(@RequestParam(defaultValue = "5") int threshold) {
        return dishService.lowStock(threshold);
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public DishResponse create(@Valid @RequestBody DishCreateRequest req) {
        return dishService.create(req);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public DishResponse update(@PathVariable Long id, @Valid @RequestBody DishUpdateRequest req) {
        return dishService.update(id, req);
    }

    @PatchMapping("/{id}/availability")
    public DishResponse updateAvailability(
            @PathVariable Long id,
            @Valid @RequestBody DishAvailabilityRequest req
    ) {
        return dishService.updateAvailability(id, req.available());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
    public void delete(@PathVariable Long id) {
        dishService.delete(id);
    }
}

