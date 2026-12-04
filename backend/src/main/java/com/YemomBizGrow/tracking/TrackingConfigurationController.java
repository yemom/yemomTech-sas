package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.common.security.CurrentUser;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.ConfigResponse;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.SnippetResponse;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.UpsertRequest;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.VerifyResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/tracking/configurations")
@Tag(name = "Tracking Configuration", description = "Google Tag Manager (GTM) configuration and verification")
public class TrackingConfigurationController {

    private final TrackingConfigurationService service;

    public TrackingConfigurationController(TrackingConfigurationService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<PageResponse<ConfigResponse>> list(
            @PathVariable UUID organizationId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.list(userId, organizationId, pageable));
    }

    @GetMapping("/{configId}")
    public ResponseEntity<ConfigResponse> get(
            @PathVariable UUID organizationId,
            @PathVariable UUID configId
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.get(userId, organizationId, configId));
    }

    @PutMapping
    public ResponseEntity<ConfigResponse> upsert(
            @PathVariable UUID organizationId,
            @Valid @RequestBody UpsertRequest request
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.upsert(userId, organizationId, request));
    }

    @PostMapping
    public ResponseEntity<ConfigResponse> create(
            @PathVariable UUID organizationId,
            @Valid @RequestBody UpsertRequest request
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.upsert(userId, organizationId, request));
    }

    @DeleteMapping("/{configId}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID organizationId,
            @PathVariable UUID configId
    ) {
        UUID userId = CurrentUser.require().id();
        service.delete(userId, organizationId, configId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{configId}/snippets")
    public ResponseEntity<SnippetResponse> getSnippets(
            @PathVariable UUID organizationId,
            @PathVariable UUID configId
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.getSnippets(userId, organizationId, configId));
    }

    @PostMapping("/{configId}/verify")
    public ResponseEntity<VerifyResponse> verify(
            @PathVariable UUID organizationId,
            @PathVariable UUID configId
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.verifyInstallation(userId, organizationId, configId));
    }
}
