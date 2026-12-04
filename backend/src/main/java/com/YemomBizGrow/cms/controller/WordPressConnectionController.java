package com.YemomBizGrow.cms.controller;

import com.YemomBizGrow.cms.dto.WordPressConnectionRequest;
import com.YemomBizGrow.cms.dto.WordPressConnectionResponse;
import com.YemomBizGrow.cms.service.WordPressConnectionService;
import com.YemomBizGrow.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/cms/wordpress/connections")
@Tag(name = "WordPress CMS Connections", description = "Connect, validate, and manage WordPress websites")
public class WordPressConnectionController {

    private final WordPressConnectionService connectionService;

    public WordPressConnectionController(WordPressConnectionService connectionService) {
        this.connectionService = connectionService;
    }

    @PostMapping
    @Operation(summary = "Connect and validate a WordPress website")
    public ResponseEntity<WordPressConnectionResponse> connect(
            @PathVariable UUID organizationId,
            @Valid @RequestBody WordPressConnectionRequest request) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(connectionService.connect(actorId, organizationId, request));
    }

    @GetMapping
    @Operation(summary = "List WordPress connections for the organization")
    public ResponseEntity<List<WordPressConnectionResponse>> list(@PathVariable UUID organizationId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(connectionService.list(actorId, organizationId));
    }

    @GetMapping("/{connectionId}")
    @Operation(summary = "Get a WordPress connection without exposing credentials")
    public ResponseEntity<WordPressConnectionResponse> get(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(connectionService.get(actorId, organizationId, connectionId));
    }

    @PostMapping("/{connectionId}/validate")
    @Operation(summary = "Validate an existing WordPress connection against the remote REST API")
    public ResponseEntity<WordPressConnectionResponse> validate(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(connectionService.validate(actorId, organizationId, connectionId));
    }

    @PostMapping("/{connectionId}/disconnect")
    @Operation(summary = "Disconnect a WordPress website and purge stored credentials")
    public ResponseEntity<WordPressConnectionResponse> disconnect(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(connectionService.disconnect(actorId, organizationId, connectionId));
    }

    @DeleteMapping("/{connectionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a disconnected WordPress connection record")
    public void delete(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId) {
        UUID actorId = CurrentUser.require().id();
        connectionService.delete(actorId, organizationId, connectionId);
    }
}
