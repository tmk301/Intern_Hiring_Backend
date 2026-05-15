package com.internhiring.backend.controller;

import com.internhiring.backend.dto.UpdateRestrictionRequest;
import com.internhiring.backend.dto.UpdateUserRoleRequest;
import com.internhiring.backend.dto.UserResponse;
import com.internhiring.backend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final UserService userService;

    @GetMapping("/users")
    public List<UserResponse> getUsers() {
        return userService.getAllUsers();
    }

    @PatchMapping("/users/{id}/role")
    public UserResponse updateUserRole(@PathVariable Long id, @Valid @RequestBody UpdateUserRoleRequest request) {
        return userService.mapToUserResponse(userService.updateUserRole(id, request.getRole()));
    }

    @PatchMapping("/users/{id}/restriction")
    public UserResponse updateUserRestriction(
            @PathVariable Long id,
            @Valid @RequestBody UpdateRestrictionRequest request,
            Authentication authentication) {
        return userService.mapToUserResponse(
                userService.setUserRestriction(id, request.getRestricted(), authentication.getName()));
    }
}
