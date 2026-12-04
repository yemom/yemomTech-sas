package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.security.ClientIpResolver;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventIngestResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.PublicEventRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/tracking")
@Tag(name = "Public Tracking", description = "Public conversion event ingestion endpoint with rate limiting and deduplication")
public class PublicTrackingController {

    private final ConversionEventService service;
    private final ClientIpResolver clientIpResolver;

    public PublicTrackingController(ConversionEventService service, ClientIpResolver clientIpResolver) {
        this.service = service;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/events")
    public ResponseEntity<EventIngestResponse> ingestPublicEvent(
            @Valid @RequestBody PublicEventRequest request,
            HttpServletRequest servletRequest
    ) {
        String clientIp = clientIpResolver.resolveClientIp(servletRequest);
        String userAgent = servletRequest.getHeader("User-Agent");
        EventIngestResponse response = service.recordPublicEvent(request, clientIp, userAgent);
        HttpStatus status = response.deduplicated() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }
}
