package com.internhiring.backend.service;

import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupabaseUserSyncServiceTests {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final SupabaseUserSyncService service = new SupabaseUserSyncService(userRepository);

    @Test
    void refusesToLinkAccountAlreadyBoundToAnotherIdentity() {
        User existing = new User();
        existing.setSupabaseId(UUID.randomUUID());
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.syncUserFromSupabase(claims(true)))
                .isInstanceOf(AccessDeniedException.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    void refusesToLinkWhenEmailIsUnconfirmed() {
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.of(new User()));

        assertThatThrownBy(() -> service.syncUserFromSupabase(claims(false)))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void linksUnboundAccountWithConfirmedEmail() {
        User existing = new User();
        when(userRepository.findByEmail("a@x.com")).thenReturn(Optional.of(existing));
        when(userRepository.save(existing)).thenReturn(existing);

        assertThat(service.syncUserFromSupabase(claims(true)).getSupabaseId()).isNotNull();
    }

    private static Claims claims(boolean emailConfirmed) {
        return Jwts.claims()
                .subject(UUID.randomUUID().toString())
                .add("email", "a@x.com")
                .add("emailConfirmed", emailConfirmed)
                .build();
    }
}
