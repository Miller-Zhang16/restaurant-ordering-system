package com.haomei.haomei.repository;

import com.haomei.haomei.entity.QueueStatus;
import com.haomei.haomei.entity.QueueTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface QueueTicketRepository extends JpaRepository<QueueTicket, Long> {

    long countByCreatedAtGreaterThanEqual(Instant start);

    List<QueueTicket> findByStatusInOrderByCreatedAtAsc(Collection<QueueStatus> statuses);

    List<QueueTicket> findByStatusOrderByCreatedAtAsc(QueueStatus status);
}
