package com.YemomBizGrow.cms.controller;

import com.YemomBizGrow.cms.dto.CmsSyncLogResponse;
import com.YemomBizGrow.cms.dto.WordPressContentCreateRequest;
import com.YemomBizGrow.cms.dto.WordPressContentPageResponse;
import com.YemomBizGrow.cms.dto.WordPressContentUpdateRequest;
import com.YemomBizGrow.cms.dto.WordPressPageResponse;
import com.YemomBizGrow.cms.dto.WordPressPostResponse;
import com.YemomBizGrow.cms.dto.WordPressSyncSummaryResponse;
import com.YemomBizGrow.cms.service.WordPressContentService;
import com.YemomBizGrow.cms.service.WordPressSyncService;
import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.common.security.CurrentUser;
import com.YemomBizGrow.common.util.Pagination;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/cms/wordpress/connections/{connectionId}")
@Tag(name = "WordPress CMS Content", description = "Manage WordPress posts, pages, publishing, and sync logs")
public class WordPressContentController {

    private final WordPressContentService contentService;
    private final WordPressSyncService syncService;

    public WordPressContentController(WordPressContentService contentService,
                                      WordPressSyncService syncService) {
        this.contentService = contentService;
        this.syncService = syncService;
    }

    /* --------------------------------- Posts --------------------------------- */

    @GetMapping("/posts")
    @Operation(summary = "List WordPress posts")
    public ResponseEntity<WordPressContentPageResponse<WordPressPostResponse>> listPosts(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "per_page", defaultValue = "10") int perPage,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "modified") String orderby,
            @RequestParam(defaultValue = "desc") String order) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.listPosts(
                actorId, organizationId, connectionId, page, perPage, search, status, orderby, order));
    }

    @GetMapping("/posts/{postId}")
    @Operation(summary = "Get a single WordPress post")
    public ResponseEntity<WordPressPostResponse> getPost(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long postId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.getPost(actorId, organizationId, connectionId, postId));
    }

    @PostMapping("/posts")
    @Operation(summary = "Create a WordPress post")
    public ResponseEntity<WordPressPostResponse> createPost(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @Valid @RequestBody WordPressContentCreateRequest request) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contentService.createPost(actorId, organizationId, connectionId, request));
    }

    @PutMapping("/posts/{postId}")
    @Operation(summary = "Update a WordPress post")
    public ResponseEntity<WordPressPostResponse> updatePost(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long postId,
            @Valid @RequestBody WordPressContentUpdateRequest request) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.updatePost(actorId, organizationId, connectionId, postId, request));
    }

    @PostMapping("/posts/{postId}/publish")
    @Operation(summary = "Explicitly publish a WordPress post")
    public ResponseEntity<WordPressPostResponse> publishPost(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long postId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.publishPost(actorId, organizationId, connectionId, postId));
    }

    @DeleteMapping("/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete (trash by default) a WordPress post")
    public void deletePost(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long postId,
            @RequestParam(defaultValue = "false") boolean force) {
        UUID actorId = CurrentUser.require().id();
        contentService.deletePost(actorId, organizationId, connectionId, postId, force);
    }

    /* --------------------------------- Pages --------------------------------- */

    @GetMapping("/pages")
    @Operation(summary = "List WordPress pages")
    public ResponseEntity<WordPressContentPageResponse<WordPressPageResponse>> listPages(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(name = "per_page", defaultValue = "10") int perPage,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "modified") String orderby,
            @RequestParam(defaultValue = "desc") String order) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.listPages(
                actorId, organizationId, connectionId, page, perPage, search, status, orderby, order));
    }

    @GetMapping("/pages/{pageId}")
    @Operation(summary = "Get a single WordPress page")
    public ResponseEntity<WordPressPageResponse> getPage(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long pageId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.getPage(actorId, organizationId, connectionId, pageId));
    }

    @PostMapping("/pages")
    @Operation(summary = "Create a WordPress page")
    public ResponseEntity<WordPressPageResponse> createPage(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @Valid @RequestBody WordPressContentCreateRequest request) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(contentService.createPage(actorId, organizationId, connectionId, request));
    }

    @PutMapping("/pages/{pageId}")
    @Operation(summary = "Update a WordPress page")
    public ResponseEntity<WordPressPageResponse> updatePage(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long pageId,
            @Valid @RequestBody WordPressContentUpdateRequest request) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.updatePage(actorId, organizationId, connectionId, pageId, request));
    }

    @PostMapping("/pages/{pageId}/publish")
    @Operation(summary = "Explicitly publish a WordPress page")
    public ResponseEntity<WordPressPageResponse> publishPage(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long pageId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.publishPage(actorId, organizationId, connectionId, pageId));
    }

    @DeleteMapping("/pages/{pageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete (trash by default) a WordPress page")
    public void deletePage(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @PathVariable long pageId,
            @RequestParam(defaultValue = "false") boolean force) {
        UUID actorId = CurrentUser.require().id();
        contentService.deletePage(actorId, organizationId, connectionId, pageId, force);
    }

    /* --------------------------------- Sync --------------------------------- */

    @GetMapping("/sync-logs")
    @Operation(summary = "List CMS synchronization logs")
    public ResponseEntity<PageResponse<CmsSyncLogResponse>> syncLogs(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(PageResponse.from(
                syncService.listSyncLogs(actorId, organizationId, connectionId, Pagination.of(page, size))));
    }

    @PostMapping("/sync")
    @Operation(summary = "Synchronize content counts and connection status with WordPress")
    public ResponseEntity<WordPressSyncSummaryResponse> sync(
            @PathVariable UUID organizationId,
            @PathVariable UUID connectionId) {
        UUID actorId = CurrentUser.require().id();
        return ResponseEntity.ok(contentService.sync(actorId, organizationId, connectionId));
    }
}
