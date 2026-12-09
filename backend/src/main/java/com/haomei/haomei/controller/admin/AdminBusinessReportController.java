package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.BusinessReportResponse;
import com.haomei.haomei.service.BusinessReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;

/**
 * 经营报表：日/月汇总与 Excel 导出。
 */
@RestController
@RequestMapping("/api/admin/reports")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
public class AdminBusinessReportController {

    private final BusinessReportService businessReportService;

    public AdminBusinessReportController(BusinessReportService businessReportService) {
        this.businessReportService = businessReportService;
    }

    @GetMapping("/business")
    public BusinessReportResponse business(
            @RequestParam(defaultValue = "day") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to
    ) {
        return businessReportService.report(granularity, from, to);
    }

    @GetMapping("/business/export")
    public void export(
            @RequestParam(defaultValue = "day") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response
    ) throws IOException {
        String filename = "business-report-" + ("month".equalsIgnoreCase(granularity) ? "monthly" : "daily")
                + "-" + LocalDate.now() + ".xlsx";
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        businessReportService.export(granularity, from, to, response.getOutputStream());
    }
}
