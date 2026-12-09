package com.haomei.haomei.service;

import com.haomei.haomei.dto.CustomerResponse;
import com.haomei.haomei.dto.PageResponse;
import com.haomei.haomei.entity.Customer;
import com.haomei.haomei.entity.Order;
import com.haomei.haomei.repository.CustomerRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;

/**
 * 会员档案：支付成功后按手机号累计消费与积分（1 元 = 1 积分）。
 */
@Service
public class CustomerService {

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Transactional
    public void accumulateOnPaid(Order order) {
        String phone = normalizePhone(order.getCustomerPhone());
        if (phone == null) {
            return;
        }
        Instant now = Instant.now();
        Customer customer = customerRepository.findByPhone(phone).orElseGet(() -> {
            Customer created = new Customer();
            created.setPhone(phone);
            created.setCreatedAt(now);
            return created;
        });
        if (order.getCustomerName() != null && !order.getCustomerName().isBlank()) {
            customer.setName(order.getCustomerName().trim());
        }
        BigDecimal amount = order.getAmount() == null ? BigDecimal.ZERO : order.getAmount();
        int earnedPoints = amount.setScale(0, RoundingMode.DOWN).intValue();
        customer.setPoints(customer.getPoints() + Math.max(earnedPoints, 0));
        customer.setTotalSpent(customer.getTotalSpent().add(amount));
        customer.setOrderCount(customer.getOrderCount() + 1);
        Instant paidAt = order.getPaidAt() == null ? now : order.getPaidAt();
        if (customer.getFirstOrderAt() == null) {
            customer.setFirstOrderAt(paidAt);
        }
        customer.setLastOrderAt(paidAt);
        customer.setUpdatedAt(now);
        customerRepository.save(customer);
    }

    /** 按手机号查询可用积分，未建档返回 0 */
    @Transactional(readOnly = true)
    public int findPoints(String phone) {
        String normalized = normalizePhone(phone);
        if (normalized == null) {
            return 0;
        }
        return customerRepository.findByPhone(normalized)
                .map(Customer::getPoints)
                .orElse(0);
    }

    /**
     * 支付成功后扣减本单使用的积分；余额不足时按实际余额扣减，避免负积分。
     */
    @Transactional
    public void deductPoints(String phone, int points) {
        String normalized = normalizePhone(phone);
        if (normalized == null || points <= 0) {
            return;
        }
        customerRepository.findByPhone(normalized).ifPresent(customer -> {
            int actual = Math.min(customer.getPoints(), points);
            if (actual <= 0) {
                return;
            }
            customer.setPoints(customer.getPoints() - actual);
            customer.setUpdatedAt(Instant.now());
            customerRepository.save(customer);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> list(String keyword, int page, int size) {
        String search = keyword == null ? "" : keyword.trim();
        Specification<Customer> spec = (root, query, cb) -> {
            if (search.isEmpty()) {
                return cb.conjunction();
            }
            String like = "%" + search.toLowerCase(Locale.ROOT) + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("phone")), like),
                    cb.like(cb.lower(root.get("name")), like)
            );
        };
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "lastOrderAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Customer> result = customerRepository.findAll(spec, pageable);
        var items = result.getContent().stream()
                .map(customer -> new CustomerResponse(
                        customer.getId(),
                        customer.getName(),
                        customer.getPhone(),
                        customer.getPoints(),
                        customer.getTotalSpent().setScale(2, RoundingMode.HALF_UP),
                        customer.getOrderCount(),
                        customer.getFirstOrderAt(),
                        customer.getLastOrderAt()))
                .toList();
        return new PageResponse<>(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    private String normalizePhone(String value) {
        if (value == null) {
            return null;
        }
        String phone = value.trim().replace(" ", "").replace("-", "");
        if (phone.isEmpty()) {
            return null;
        }
        return phone.length() > 32 ? phone.substring(0, 32) : phone;
    }
}
