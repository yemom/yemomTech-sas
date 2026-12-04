package com.YemomBizGrow.cms.service;

import com.YemomBizGrow.cms.dto.CmsSyncLogResponse;
import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncLog;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.entity.CmsSyncStatus;
import com.YemomBizGrow.cms.repository.CmsConnectionRepository;
import com.YemomBizGrow.cms.repository.CmsSyncLogRepository;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class WordPressSyncService {

    private static final Logger log = LoggerFactory.getLogger(WordPressSyncService.class);

    private final CmsSyncLogRepository syncLogRepository;
    private final CmsConnectionRepository connectionRepository;
    private final AccessControlService accessControl;

    public WordPressSyncService(CmsSyncLogRepository syncLogRepository,
                                CmsConnectionRepository connectionRepository,
                                AccessControlService accessControl) {
        this.syncLogRepository = syncLogRepository;
        this.connectionRepository = connectionRepository;
        this.accessControl = accessControl;
    }

    @Transactional
    public void recordSuccess(UUID connectionId, UUID organizationId, UUID actorId,
                              CmsSyncOperation operation, CmsResourceType resourceType, String remoteResourceId) {
        CmsSyncLog log = new CmsSyncLog();
        log.setConnectionId(connectionId);
        log.setOrganizationId(organizationId);
        log.setExecutedBy(actorId);
        log.setOperation(operation);
        log.setResourceType(resourceType);
        log.setRemoteResourceId(remoteResourceId);
        log.setStatus(CmsSyncStatus.SUCCESS);
        syncLogRepository.save(log);
    }

    /**
     * Records a failed CMS operation in an isolated {@code REQUIRES_NEW} transaction so the failure
     * audit row persists even if the caller's outer transaction rolls back.
     * Guards against uncommitted or missing {@code connectionId} rows to prevent FK violations
     * from masking the upstream {@link com.YemomBizGrow.cms.exception.CmsProviderException}.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(UUID connectionId, UUID organizationId, UUID actorId,
                              CmsSyncOperation operation, CmsResourceType resourceType,
                              String remoteResourceId, String errorCode, String sanitizedMessage) {
        if (connectionId == null || !connectionRepository.existsById(connectionId)) {
            log.warn("Skipping failure sync log for uncommitted or missing connectionId={}", connectionId);
            return;
        }
        CmsSyncLog entry = new CmsSyncLog();
        entry.setConnectionId(connectionId);
        entry.setOrganizationId(organizationId);
        entry.setExecutedBy(actorId);
        entry.setOperation(operation);
        entry.setResourceType(resourceType);
        entry.setRemoteResourceId(remoteResourceId);
        entry.setStatus(CmsSyncStatus.FAILURE);
        entry.setErrorCode(truncate(errorCode, 64));
        entry.setSanitizedErrorMessage(truncate(sanitizedMessage, 500));
        syncLogRepository.save(entry);
    }

    public Page<CmsSyncLogResponse> listSyncLogs(UUID actorId, UUID organizationId, UUID connectionId, Pageable pageable) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        CmsConnection connection = connectionRepository.findByIdAndOrganizationId(connectionId, organizationId)
                .orElseThrow(() -> NotFoundException.resource("WordPress connection"));
        return syncLogRepository.findAllByConnectionIdAndOrganizationIdOrderByExecutedAtDesc(
                        connection.getId(), organizationId, pageable)
                .map(CmsSyncLogResponse::from);
    }

    private String truncate(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max);
    }
}
