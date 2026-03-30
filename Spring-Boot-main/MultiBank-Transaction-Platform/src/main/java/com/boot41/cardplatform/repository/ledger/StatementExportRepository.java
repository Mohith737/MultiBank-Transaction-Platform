package com.boot41.cardplatform.repository.ledger;

import com.boot41.cardplatform.entity.ledger.StatementExportEntity;
import com.boot41.cardplatform.entity.ledger.StatementExportStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StatementExportRepository extends JpaRepository<StatementExportEntity, UUID> {

    Optional<StatementExportEntity> findByIdAndUser_Id(UUID id, UUID userId);

    List<StatementExportEntity> findTop10ByStatusOrderByRequestedAtAsc(StatementExportStatus status);

    @Modifying
    @Query("""
            update StatementExportEntity e
               set e.status = :nextStatus,
                   e.startedAt = :startedAt
             where e.id = :exportId
               and e.status = :currentStatus
            """)
    int transitionToProcessing(
            @Param("exportId") UUID exportId,
            @Param("currentStatus") StatementExportStatus currentStatus,
            @Param("nextStatus") StatementExportStatus nextStatus,
            @Param("startedAt") OffsetDateTime startedAt);
}
