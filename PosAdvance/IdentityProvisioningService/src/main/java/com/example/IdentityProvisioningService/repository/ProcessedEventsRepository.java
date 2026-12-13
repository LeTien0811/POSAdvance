package com.example.IdentityProvisioningService.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.IdentityProvisioningService.entity.ProcessedEvents;

public interface ProcessedEventsRepository
                extends JpaRepository<ProcessedEvents, String> {
        boolean existsByEventIdAndStatusIn(String eventId, List<String> eventStatus);

        boolean existsByEventId(String eventId);

        Optional<ProcessedEvents> findByEventId(String eventId);

        @Query("""
                            SELECT COUNT(e) > 0 FROM ProcessedEvents e
                            WHERE e.aggregateType = :aggregateType
                              AND e.aggregateId = :aggregateId
                              AND e.aggregateVersion >= :aggregateVersion
                              AND e.status = 'PROCESSED'
                        """)
        boolean existsNewerOrEqualProcessedVersion(
                        @Param("aggregateType") String aggregateType,
                        @Param("aggregateId") String aggregateId,
                        @Param("aggregateVersion") Long aggregateVersion);
}
