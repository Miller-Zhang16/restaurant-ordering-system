package com.haomei.haomei.controller;

import com.haomei.haomei.dto.QueueCreateRequest;
import com.haomei.haomei.dto.QueueTicketResponse;
import com.haomei.haomei.service.QueueService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/queue")
public class QueueController {

    private final QueueService queueService;

    public QueueController(QueueService queueService) {
        this.queueService = queueService;
    }

    @PostMapping
    public QueueTicketResponse create(@Valid @RequestBody QueueCreateRequest req) {
        return queueService.create(req);
    }

    @GetMapping("/{id}")
    public QueueTicketResponse get(@PathVariable Long id) {
        return queueService.get(id);
    }
}
