package com.YemomBizGrow.cms.controller;

import com.YemomBizGrow.cms.service.CmsProviderRegistry;
import com.YemomBizGrow.cms.service.CmsProviderRegistry.CmsProviderStatus;
import com.YemomBizGrow.common.security.CurrentUser;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/cms/providers")
public class CmsProviderController {

    private final CmsProviderRegistry registry;
    private final AccessControlService accessControlService;

    public CmsProviderController(CmsProviderRegistry registry, AccessControlService accessControlService) {
        this.registry = registry;
        this.accessControlService = accessControlService;
    }

    @GetMapping
    public ResponseEntity<List<CmsProviderStatus>> listProviders(@PathVariable UUID organizationId) {
        UUID userId = CurrentUser.require().id();
        accessControlService.requirePermission(userId, organizationId, Permission.CMS_VIEW);
        return ResponseEntity.ok(registry.listProviders());
    }
}
