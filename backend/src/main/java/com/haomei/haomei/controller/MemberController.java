package com.haomei.haomei.controller;

import com.haomei.haomei.dto.MemberPointsResponse;
import com.haomei.haomei.service.CustomerService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 顾客端会员信息：按手机号查询可用积分。
 */
@RestController
@RequestMapping("/api/members")
public class MemberController {

    private final CustomerService customerService;

    public MemberController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @GetMapping("/points")
    public MemberPointsResponse points(@RequestParam String phone) {
        return new MemberPointsResponse(phone, customerService.findPoints(phone));
    }
}
