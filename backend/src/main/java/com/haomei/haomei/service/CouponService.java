package com.haomei.haomei.service;

import com.haomei.haomei.dto.CouponResponse;
import com.haomei.haomei.dto.CouponSaveRequest;
import com.haomei.haomei.entity.Coupon;
import com.haomei.haomei.entity.CouponType;
import com.haomei.haomei.repository.CouponRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 优惠券校验、折扣计算与后台维护。
 */
@Service
public class CouponService {

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    /** 校验通过后的券与本次减免金额 */
    public record AppliedCoupon(Coupon coupon, BigDecimal discount) {
    }

    /**
     * 校验券码对当前订单金额是否可用，并计算减免金额（不修改已用数量）。
     */
    @Transactional(readOnly = true)
    public AppliedCoupon validate(String rawCode, BigDecimal originalAmount) {
        String code = normalizeCode(rawCode);
        if (code == null) {
            throw new IllegalArgumentException("请输入优惠券码");
        }
        Coupon coupon = couponRepository.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("优惠券不存在：" + code));
        if (!coupon.isEnabled()) {
            throw new IllegalArgumentException("优惠券已停用");
        }
        Instant now = Instant.now();
        if (coupon.getStartAt() != null && now.isBefore(coupon.getStartAt())) {
            throw new IllegalArgumentException("优惠券尚未生效");
        }
        if (coupon.getEndAt() != null && now.isAfter(coupon.getEndAt())) {
            throw new IllegalArgumentException("优惠券已过期");
        }
        if (coupon.getTotalQuantity() > 0 && coupon.getUsedQuantity() >= coupon.getTotalQuantity()) {
            throw new IllegalArgumentException("优惠券已领完");
        }
        BigDecimal original = originalAmount.setScale(2, RoundingMode.HALF_UP);
        if (original.compareTo(coupon.getMinAmount()) < 0) {
            throw new IllegalArgumentException("订单满 ¥ " + coupon.getMinAmount().toPlainString() + " 才能使用该券");
        }
        BigDecimal discount;
        if (coupon.getType() == CouponType.AMOUNT) {
            discount = coupon.getValue();
        } else {
            discount = original.multiply(BigDecimal.ONE.subtract(coupon.getValue()));
        }
        discount = discount.setScale(2, RoundingMode.HALF_UP);
        if (discount.compareTo(original) > 0) {
            discount = original;
        }
        if (discount.signum() <= 0) {
            throw new IllegalArgumentException("该优惠券不满足使用条件");
        }
        return new AppliedCoupon(coupon, discount);
    }

    /** 支付成功后累加券的使用次数；券已删除时忽略 */
    @Transactional
    public void consume(String rawCode) {
        String code = normalizeCode(rawCode);
        if (code == null) {
            return;
        }
        couponRepository.findByCode(code).ifPresent(coupon -> {
            coupon.setUsedQuantity(coupon.getUsedQuantity() + 1);
            couponRepository.save(coupon);
        });
    }

    @Transactional(readOnly = true)
    public List<CouponResponse> list(String keyword) {
        String search = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return couponRepository.findAllByOrderByCreatedAtDescIdDesc().stream()
                .filter(c -> search.isEmpty()
                        || c.getCode().toLowerCase(Locale.ROOT).contains(search)
                        || c.getName().toLowerCase(Locale.ROOT).contains(search))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public CouponResponse create(CouponSaveRequest req) {
        Coupon coupon = new Coupon();
        apply(coupon, req, true);
        coupon.setUsedQuantity(0);
        coupon.setCreatedAt(Instant.now());
        return toResponse(couponRepository.save(coupon));
    }

    @Transactional
    public CouponResponse update(Long id, CouponSaveRequest req) {
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("优惠券不存在：" + id));
        apply(coupon, req, false);
        return toResponse(couponRepository.save(coupon));
    }

    @Transactional
    public void delete(Long id) {
        Coupon coupon = couponRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("优惠券不存在：" + id));
        couponRepository.delete(coupon);
    }

    private void apply(Coupon coupon, CouponSaveRequest req, boolean creating) {
        String code = normalizeCode(req.code());
        if (code == null || code.length() > 32) {
            throw new IllegalArgumentException("券码不能为空且不超过 32 位");
        }
        String currentCode = coupon.getCode();
        if (creating || !code.equalsIgnoreCase(currentCode == null ? "" : currentCode)) {
            if (couponRepository.existsByCode(code)) {
                throw new IllegalArgumentException("券码已存在：" + code);
            }
        }
        coupon.setCode(code);
        coupon.setName(req.name() == null ? "" : req.name().trim());
        CouponType type;
        try {
            type = CouponType.valueOf(req.type().trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("优惠券类型不合法：" + req.type());
        }
        coupon.setType(type);
        BigDecimal value = req.value() == null ? BigDecimal.ZERO : req.value();
        if (type == CouponType.AMOUNT) {
            if (value.signum() <= 0) {
                throw new IllegalArgumentException("减免金额必须大于 0");
            }
        } else if (value.compareTo(BigDecimal.ZERO) <= 0 || value.compareTo(BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("折扣率需在 0 与 1 之间，如 0.9 表示九折");
        }
        coupon.setValue(value.setScale(2, RoundingMode.HALF_UP));
        BigDecimal minAmount = req.minAmount() == null ? BigDecimal.ZERO : req.minAmount();
        if (minAmount.signum() < 0) {
            throw new IllegalArgumentException("最低消费金额不能为负数");
        }
        coupon.setMinAmount(minAmount.setScale(2, RoundingMode.HALF_UP));
        coupon.setStartAt(req.startAt());
        coupon.setEndAt(req.endAt());
        if (req.startAt() != null && req.endAt() != null && req.endAt().isBefore(req.startAt())) {
            throw new IllegalArgumentException("结束时间不能早于开始时间");
        }
        coupon.setTotalQuantity(req.totalQuantity() == null ? 0 : Math.max(req.totalQuantity(), 0));
        coupon.setEnabled(req.enabled() == null || req.enabled());
    }

    private String normalizeCode(String rawCode) {
        if (rawCode == null) {
            return null;
        }
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        return code.isEmpty() ? null : code;
    }

    private CouponResponse toResponse(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getName(),
                coupon.getType().name(),
                coupon.getValue().setScale(2, RoundingMode.HALF_UP),
                coupon.getMinAmount().setScale(2, RoundingMode.HALF_UP),
                coupon.getStartAt(),
                coupon.getEndAt(),
                coupon.getTotalQuantity(),
                coupon.getUsedQuantity(),
                coupon.isEnabled(),
                coupon.getCreatedAt());
    }
}
