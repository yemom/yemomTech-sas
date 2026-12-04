package com.YemomBizGrow.tracking;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrackingConfigurationRepository extends JpaRepository<TrackingConfiguration, UUID> {

    Page<TrackingConfiguration> findByOrganizationId(UUID organizationId, Pageable pageable);

    List<TrackingConfiguration> findByOrganizationIdAndEnabled(UUID organizationId, boolean enabled);

    Optional<TrackingConfiguration> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<TrackingConfiguration> findByOrganizationIdAndWebsiteIdAndProvider(
            UUID organizationId, UUID websiteId, TrackingProvider provider);

    boolean existsByOrganizationIdAndWebsiteIdAndProvider(
            UUID organizationId, UUID websiteId, TrackingProvider provider);

    long countByOrganizationId(UUID organizationId);
}
