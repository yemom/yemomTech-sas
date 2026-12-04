package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.common.security.CurrentUser;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ConversionFunnelResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ConversionSummaryResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventIngestResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ServerEventRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/conversions")
@Tag(name = "Conversions", description = "Conversion event ingestion, summaries, and funnel analytics")
public class ConversionEventController {

    private final ConversionEventService service;

    public ConversionEventController(ConversionEventService service) {
        this.service = service;
    }

    @PostMapping("/events")
    public ResponseEntity<EventIngestResponse> recordServerEvent(
            @PathVariable UUID organizationId,
            @Valid @RequestBody ServerEventRequest request
    ) {
        UUID userId = CurrentUser.require().id();
        EventIngestResponse response = service.recordServerEvent(userId, organizationId, request);
        HttpStatus status = response.deduplicated() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping("/events")
    public ResponseEntity<PageResponse<EventResponse>> listEvents(
            @PathVariable UUID organizationId,
            @RequestParam(required = false) TrackingEventType eventType,
            @PageableDefault(size = 25, sort = "receivedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.listEvents(userId, organizationId, eventType, pageable));
    }

    @GetMapping("/summary")
    public ResponseEntity<ConversionSummaryResponse> getSummary(
            @PathVariable UUID organizationId,
            @RequestParam(defaultValue = "30") int days
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.getSummary(userId, organizationId, days));
    }

    @GetMapping("/funnel")
    public ResponseEntity<ConversionFunnelResponse> getFunnel(
            @PathVariable UUID organizationId,
            @RequestParam(defaultValue = "30") int days
    ) {
        UUID userId = CurrentUser.require().id();
        return ResponseEntity.ok(service.getFunnel(userId, organizationId, days));
    }
}
