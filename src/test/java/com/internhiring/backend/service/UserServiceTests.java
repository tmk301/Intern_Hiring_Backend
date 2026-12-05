package com.internhiring.backend.service;

import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTests {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final UserService userService = new UserService(userRepository);

    @Test
    void preventsAdminFromDemotingSelf() {
        User admin = adminUser(1L, "admin@example.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> userService.updateUserRole(1L, Role.CANDIDATE, "admin@example.com"))
                .isInstanceOf(AccessDeniedException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void preventsDemotingLastRemainingAdmin() {
        User admin = adminUser(2L, "other-admin@example.com");
        when(userRepository.findById(2L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.updateUserRole(2L, Role.MODERATOR, "caller@example.com"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void preventsDeletingSelfOrLastAdmin() {
        User admin = adminUser(1L, "admin@example.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> userService.deleteUser(1L, "admin@example.com"))
                .isInstanceOf(AccessDeniedException.class);

        when(userRepository.countByRole(Role.ADMIN)).thenReturn(1L);
        assertThatThrownBy(() -> userService.deleteUser(1L, "another@example.com"))
                .isInstanceOf(IllegalArgumentException.class);

        verify(userRepository, never()).delete(any());
    }

    @Test
    void computesMemberStatusFromExpireTimestampRatherThanStaleFlag() {
        User expired = new User();
        expired.setId(10L);
        expired.setEmail("u1@example.com");
        expired.setMember(true); // stale DB flag before hourly scheduler runs
        expired.setMemberExpireAt(LocalDateTime.now().minusMinutes(5));

        User active = new User();
        active.setId(11L);
        active.setEmail("u2@example.com");
        active.setMember(false);
        active.setMemberExpireAt(LocalDateTime.now().plusDays(10));

        assertThat(userService.mapToUserResponse(expired).isMember()).isFalse();
        assertThat(userService.mapToUserResponse(active).isMember()).isTrue();
    }

    private static User adminUser(Long id, String email) {
        User user = new User();
        user.setId(id);
        user.setEmail(email);
        user.setRole(Role.ADMIN);
        return user;
    }
}
