package com.internhiring.backend.service;

import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.repository.UserRepository;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SupabaseUserSyncService {

    private final UserRepository userRepository;

    @Transactional
    public User syncUserFromSupabase(Claims claims) {
        String supabaseIdStr = claims.getSubject();
        String email = claims.get("email", String.class);

        if (supabaseIdStr == null || email == null) {
            throw new IllegalArgumentException("Missing supabase_id or email in JWT claims");
        }

        UUID supabaseId = UUID.fromString(supabaseIdStr);

        User user = userRepository.findBySupabaseId(supabaseId)
                .orElseGet(() -> {
                    log.info("Creating new user from Supabase: {} ({})", email, supabaseId);
                    User newUser = new User();
                    newUser.setSupabaseId(supabaseId);
                    newUser.setEmail(email);
                    newUser.setRole(Role.CANDIDATE);
                    return newUser;
                });

        if (user.getSupabaseId() == null) {
            user.setSupabaseId(supabaseId);
        }

        return userRepository.save(user);
    }
}
