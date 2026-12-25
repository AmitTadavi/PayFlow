package com.payflow.controller;

import com.payflow.config.OpenApiConfig;
import com.payflow.dto.NotificationResponse;
import com.payflow.dto.PageResponse;
import com.payflow.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications", description = "Asynchronous transaction notifications delivered via Kafka")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH_SCHEME)
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "List paginated notifications for the authenticated user")
    public ResponseEntity<PageResponse<NotificationResponse>> list(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(
                notificationService.getMyNotifications(authentication.getName(), PageRequest.of(safePage, safeSize))
        );
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark one of the authenticated user's notifications as read")
    public ResponseEntity<NotificationResponse> markRead(
            Authentication authentication,
            @PathVariable Long id) {
        return ResponseEntity.ok(notificationService.markAsRead(authentication.getName(), id));
    }
}
