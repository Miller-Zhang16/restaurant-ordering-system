package com.haomei.haomei.service.websocket;

import com.haomei.haomei.repository.TableSessionRepository;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
public class RealtimeNotificationService {

    private final SimpMessagingTemplate messagingTemplate;
    private final TableSessionRepository tableSessionRepository;

    public RealtimeNotificationService(SimpMessagingTemplate messagingTemplate, TableSessionRepository tableSessionRepository) {
        this.messagingTemplate = messagingTemplate;
        this.tableSessionRepository = tableSessionRepository;
    }

    public void broadcastOrderUpdate(OrderUpdateMessage msg) {
        // 管理端订阅全量订单；顾客端只能订阅自己桌台的 token 频道
        messagingTemplate.convertAndSend("/topic/admin/orders", msg);
        tableSessionRepository.findByTableNo(msg.tableNo())
                .ifPresent(t -> messagingTemplate.convertAndSend("/topic/tables/" + t.getToken(), msg));
    }

    public void broadcastMenuUpdate(MenuUpdateMessage msg) {
        messagingTemplate.convertAndSend("/topic/menu", msg);
    }
}

