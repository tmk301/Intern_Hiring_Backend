package com.internhiring.backend.controller;

import com.internhiring.backend.dto.UpdateRoleRequest;
import com.internhiring.backend.dto.UpdateUserRequest;
import com.internhiring.backend.dto.UserResponse;
import com.internhiring.backend.entity.AuditAction;
import com.internhiring.backend.entity.AuditTargetType;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.exception.UserNotFoundException;
import com.internhiring.backend.service.AuditLogService;
import com.internhiring.backend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AuditLogService auditLogService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> getAllUsers() {
        return userService.getAllUsers();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> getUserById(@PathVariable Long id) {
        User user = userService.getUserById(id)
                .orElseThrow(() -> new UserNotFoundException("User not found with id: " + id));
        return ResponseEntity.ok(userService.mapToUserResponse(user));
    }

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(@AuthenticationPrincipal UserDetails userDetails) {
        User user = userService.getUserByEmail(userDetails.getUsername())
                .orElseThrow(() -> new UserNotFoundException("Current user not found"));
        return ResponseEntity.ok(userService.mapToUserResponse(user));
    }

    @PutMapping("/me")
    public ResponseEntity<UserResponse> updateCurrentUser(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody UpdateUserRequest request) {
        User user = userService.getUserByEmail(userDetails.getUsername())
                .orElseThrow(() -> new UserNotFoundException("Current user not found"));
        User updatedUser = userService.updateUser(user.getId(), request);
        return ResponseEntity.ok(userService.mapToUserResponse(updatedUser));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request) {
        User updatedUser = userService.updateUser(id, request);
        return ResponseEntity.ok(userService.mapToUserResponse(updatedUser));
    }

    @PutMapping("/{id}/role")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateRoleRequest request,
            Authentication authentication) {
        Role previousRole = userService.getUserById(id).map(User::getRole).orElse(null);
        User updatedUser = userService.updateUserRole(id, request.getRole(), authentication.getName());
        auditLogService.record(
                AuditAction.USER_ROLE_UPDATED,
                AuditTargetType.USER,
                id,
                "Updated user role for " + updatedUser.getEmail(),
                Map.of(
                        "email", updatedUser.getEmail(),
                        "previousRole", previousRole == null ? "" : previousRole.name(),
                        "newRole", updatedUser.getRole().name()));
        return ResponseEntity.ok(userService.mapToUserResponse(updatedUser));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id, Authentication authentication) {
        User deletedUser = userService.deleteUser(id, authentication.getName());
        auditLogService.record(
                AuditAction.USER_DELETED,
                AuditTargetType.USER,
                id,
                "Deleted user " + deletedUser.getEmail(),
                Map.of("email", deletedUser.getEmail()));
        return ResponseEntity.noContent().build();
    }
}
