package com.internhiring.backend.controller;

import com.internhiring.backend.dto.NotificationResponse;
import com.internhiring.backend.util.Translator;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class NotificationController {
    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> getMynotifications(@AuthenticationPrincipal AuthenticatedUser principal){
        return ResponseEntity.ok(notificationService.getUserNotifications(principal.getId()));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<?> getUnreadCount(@AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(Map.of("unreadCount", notificationService.getUnreadCount(principal.getId())));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<?> markAsRead(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser principal) {
        notificationService.markAsRead(principal.getId(), id);
        return ResponseEntity.ok(Map.of("message", Translator.toLocale("api.success.read")));
    }

    @PostMapping("/read-all")
    public ResponseEntity<?> markAllAsRead(@AuthenticationPrincipal AuthenticatedUser principal) {
        notificationService.markAllAsRead(principal.getId());
        return ResponseEntity.ok(Map.of("message", "All notifications marked as read"));
    }

    @DeleteMapping("/bulk")
    public ResponseEntity<?> deleteNotifications(@RequestBody List<Long> ids, @AuthenticationPrincipal AuthenticatedUser principal) {
        notificationService.deleteNotifications(principal.getId(), ids);
        return ResponseEntity.ok(Map.of("message", "Notifications deleted"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteNotification(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser principal) {
        notificationService.deleteNotification(principal.getId(), id);
        return ResponseEntity.ok(Map.of("message", "Notification deleted"));
    }

    @DeleteMapping
    public ResponseEntity<?> deleteAllNotifications(@AuthenticationPrincipal AuthenticatedUser principal) {
        notificationService.deleteAllNotifications(principal.getId());
        return ResponseEntity.ok(Map.of("message", "All notifications deleted"));
    }

}
