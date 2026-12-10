package com.haomei.haomei.controller.admin;

import com.haomei.haomei.dto.QueueTicketResponse;
import com.haomei.haomei.service.QueueService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/queue")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_CASHIER')")
public class AdminQueueController {

    private final QueueService queueService;

    public AdminQueueController(QueueService queueService) {
        this.queueService = queueService;
    }

    @GetMapping
    public List<QueueTicketResponse> list(@RequestParam(required = false) String status) {
        return queueService.list(status);
    }

    @PostMapping("/{id}/call")
    public QueueTicketResponse call(@PathVariable Long id) {
        return queueService.call(id);
    }

    @PostMapping("/{id}/seat")
    public QueueTicketResponse seat(@PathVariable Long id) {
        return queueService.seat(id);
    }

    @PostMapping("/{id}/cancel")
    public QueueTicketResponse cancel(@PathVariable Long id) {
        return queueService.cancel(id);
    }
}
