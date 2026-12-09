package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.CouponResponse;
import com.haomei.haomei.dto.CouponSaveRequest;
import com.haomei.haomei.service.CouponService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 优惠券管理：仅店长可维护。
 */
@RestController
@RequestMapping("/api/admin/coupons")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminCouponController {

    private final CouponService couponService;

    public AdminCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping
    public List<CouponResponse> list(@RequestParam(required = false) String keyword) {
        return couponService.list(keyword);
    }

    @PostMapping
    public CouponResponse create(@Valid @RequestBody CouponSaveRequest req) {
        return couponService.create(req);
    }

    @PutMapping("/{id}")
    public CouponResponse update(@PathVariable Long id, @Valid @RequestBody CouponSaveRequest req) {
        return couponService.update(id, req);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable Long id) {
        couponService.delete(id);
    }
}
