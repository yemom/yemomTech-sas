package com.YemomBizGrow.tracking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface VisitorAttributionRepository extends JpaRepository<VisitorAttribution, UUID> {

    Optional<VisitorAttribution> findByOrganizationIdAndClientId(UUID organizationId, String clientId);
}
