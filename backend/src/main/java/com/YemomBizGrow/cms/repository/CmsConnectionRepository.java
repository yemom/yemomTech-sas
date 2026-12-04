package com.YemomBizGrow.cms.repository;

import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsProvider;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CmsConnectionRepository extends JpaRepository<CmsConnection, UUID> {

    List<CmsConnection> findAllByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    Optional<CmsConnection> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<CmsConnection> findByOrganizationIdAndProviderAndSiteUrl(
            UUID organizationId, CmsProvider provider, String siteUrl);

    boolean existsByOrganizationIdAndProviderAndSiteUrl(
            UUID organizationId, CmsProvider provider, String siteUrl);

    long countByOrganizationId(UUID organizationId);
}
