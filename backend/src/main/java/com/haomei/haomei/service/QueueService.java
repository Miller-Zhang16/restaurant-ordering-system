package com.haomei.haomei.service;

import com.haomei.haomei.dto.QueueCreateRequest;
import com.haomei.haomei.dto.QueueTicketResponse;
import com.haomei.haomei.entity.QueueStatus;
import com.haomei.haomei.entity.QueueTicket;
import com.haomei.haomei.repository.QueueTicketRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

/**
 * 排队叫号：取号、叫号、入座、取消。
 */
@Service
public class QueueService {

    private final QueueTicketRepository queueTicketRepository;

    public QueueService(QueueTicketRepository queueTicketRepository) {
        this.queueTicketRepository = queueTicketRepository;
    }

    @Transactional
    public QueueTicketResponse create(QueueCreateRequest req) {
        Instant now = Instant.now();
        Instant dayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant();
        long todayCount = queueTicketRepository.countByCreatedAtGreaterThanEqual(dayStart);

        QueueTicket ticket = new QueueTicket();
        ticket.setTicketNo(String.format("A%03d", todayCount + 1));
        ticket.setName(trimToLength(req.name(), 50));
        ticket.setPhone(normalizePhone(req.phone()));
        ticket.setDiners(req.diners());
        ticket.setStatus(QueueStatus.WAITING);
        ticket.setCreatedAt(now);
        return toResponse(queueTicketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public QueueTicketResponse get(Long id) {
        return toResponse(require(id));
    }

    @Transactional(readOnly = true)
    public List<QueueTicketResponse> list(String status) {
        List<QueueTicket> tickets;
        if (status == null || status.isBlank()) {
            tickets = queueTicketRepository.findByStatusInOrderByCreatedAtAsc(
                    List.of(QueueStatus.WAITING, QueueStatus.CALLED));
        } else {
            tickets = queueTicketRepository.findByStatusOrderByCreatedAtAsc(parseStatus(status));
        }
        return tickets.stream().map(this::toResponse).toList();
    }

    @Transactional
    public QueueTicketResponse call(Long id) {
        QueueTicket ticket = require(id);
        if (ticket.getStatus() != QueueStatus.WAITING) {
            throw new IllegalArgumentException("仅等待中的号码可以叫号");
        }
        ticket.setStatus(QueueStatus.CALLED);
        ticket.setCalledAt(Instant.now());
        return toResponse(queueTicketRepository.save(ticket));
    }

    @Transactional
    public QueueTicketResponse seat(Long id) {
        QueueTicket ticket = require(id);
        if (ticket.getStatus() != QueueStatus.WAITING && ticket.getStatus() != QueueStatus.CALLED) {
            throw new IllegalArgumentException("当前号码不可入座");
        }
        ticket.setStatus(QueueStatus.SEATED);
        ticket.setSeatedAt(Instant.now());
        return toResponse(queueTicketRepository.save(ticket));
    }

    @Transactional
    public QueueTicketResponse cancel(Long id) {
        QueueTicket ticket = require(id);
        if (ticket.getStatus() != QueueStatus.WAITING && ticket.getStatus() != QueueStatus.CALLED) {
            throw new IllegalArgumentException("当前号码不可取消");
        }
        ticket.setStatus(QueueStatus.CANCELLED);
        ticket.setCancelledAt(Instant.now());
        return toResponse(queueTicketRepository.save(ticket));
    }

    private QueueTicket require(Long id) {
        return queueTicketRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("排队号码不存在：" + id));
    }

    private QueueStatus parseStatus(String value) {
        try {
            return QueueStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("未知的排队状态：" + value);
        }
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

    private String trimToLength(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private QueueTicketResponse toResponse(QueueTicket ticket) {
        return new QueueTicketResponse(
                ticket.getId(),
                ticket.getTicketNo(),
                ticket.getName(),
                ticket.getPhone(),
                ticket.getDiners(),
                ticket.getStatus().name(),
                ticket.getCreatedAt(),
                ticket.getCalledAt(),
                ticket.getSeatedAt()
        );
    }
}
