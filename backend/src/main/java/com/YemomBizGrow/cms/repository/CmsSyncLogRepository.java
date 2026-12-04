package com.YemomBizGrow.cms.repository;

import com.YemomBizGrow.cms.entity.CmsSyncLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CmsSyncLogRepository extends JpaRepository<CmsSyncLog, UUID> {

    Page<CmsSyncLog> findAllByConnectionIdAndOrganizationIdOrderByExecutedAtDesc(
            UUID connectionId, UUID organizationId, Pageable pageable);
}
