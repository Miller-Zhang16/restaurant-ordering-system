package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.TodayStatsResponse;
import com.haomei.haomei.service.AdminStatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final AdminStatsService adminStatsService;

    public AdminStatsController(AdminStatsService adminStatsService) {
        this.adminStatsService = adminStatsService;
    }

    @GetMapping("/today")
    public TodayStatsResponse today() {
        return adminStatsService.today();
    }
}
