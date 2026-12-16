package com.internhiring.backend.social;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
class UserPresenceService {
    record PresenceChanged(long userId, List<Long> peerIds) {}

    private final NetworkStore db;
    private final ApplicationEventPublisher events;

    private final Map<Long, Set<String>> userSessions = new ConcurrentHashMap<>();
    private final Map<String, Long> sessionUsers = new ConcurrentHashMap<>();

    boolean isOnline(long userId) {
        Set<String> sessions = userSessions.get(userId);
        return sessions != null && !sessions.isEmpty();
    }

    void markConnected(long userId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        sessionUsers.put(sessionId, userId);
        Set<String> sessions = userSessions.computeIfAbsent(userId, k -> ConcurrentHashMap.newKeySet());
        boolean becameOnline = sessions.isEmpty();
        sessions.add(sessionId);
        touchLastSeen(userId);
        if (becameOnline) {
            broadcastPresenceToPeers(userId);
        }
    }

    void markDisconnected(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        Long userId = sessionUsers.remove(sessionId);
        if (userId == null) return;
        Set<String> sessions = userSessions.get(userId);
        boolean becameOffline = false;
        if (sessions != null) {
            sessions.remove(sessionId);
            if (sessions.isEmpty()) {
                userSessions.remove(userId, sessions);
                becameOffline = true;
            }
        }
        touchLastSeen(userId);
        if (becameOffline) {
            broadcastPresenceToPeers(userId);
        }
    }

    void touchLastSeen(long userId) {
        try {
            Map<String, Object> args = Map.of("userId", userId, "now", LocalDateTime.now());
            int updated = db.update("update social.user_presence set last_seen_at=:now where user_id=:userId", args);
            if (updated == 0) {
                db.update("insert into social.user_presence(user_id,last_seen_at) values(:userId,:now)", args);
            }
        } catch (Exception ex) {
            log.debug("Skipped presence touch for user {}: {}", userId, ex.getMessage());
        }
    }

    void clearInMemoryForTests() {
        userSessions.clear();
        sessionUsers.clear();
    }

    private void broadcastPresenceToPeers(long userId) {
        try {
            List<Long> peers = db.rows("""
                    select case when t.low_id=:userId then t.high_id else t.low_id end as peer_id
                    from social.conversations t
                    where t.low_id=:userId or t.high_id=:userId
                    """, Map.of("userId", userId), Long.class);
            if (!peers.isEmpty()) {
                events.publishEvent(new PresenceChanged(userId, peers));
            }
        } catch (Exception ex) {
            log.debug("Skipped presence broadcast for user {}: {}", userId, ex.getMessage());
        }
    }
}
