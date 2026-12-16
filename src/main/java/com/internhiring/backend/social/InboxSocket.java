package com.internhiring.backend.social;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.security.AuthenticatedUser;
import com.internhiring.backend.security.CustomUserDetailsService;
import com.internhiring.backend.security.SupabaseTokenVerificationService;
import jakarta.annotation.PreDestroy;
import java.security.Principal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.*;
import org.springframework.messaging.simp.config.*;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.messaging.support.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

@Configuration
@EnableWebSocketMessageBroker
class InboxSocket implements WebSocketMessageBrokerConfigurer {
    private static final long HEARTBEAT_MS = 25_000L;
    private final SupabaseTokenVerificationService tokens;
    private final CustomUserDetailsService users;
    private final ObjectMapper json;
    private final SocialAccess access;
    private final UserPresenceService presence;
    private final String[] origins;
    private final String[] patterns;
    private final ThreadPoolTaskScheduler heartbeatScheduler;
    private final Map<String,WebSocketSession> sockets=new ConcurrentHashMap<>();
    private final Map<String,Long> expires=new ConcurrentHashMap<>();

    InboxSocket(SupabaseTokenVerificationService tokens, CustomUserDetailsService users, ObjectMapper json, SocialAccess access,
                UserPresenceService presence,
                @Value("${cors.allowed-origins}") String[] origins, @Value("${cors.allowed-origin-patterns}") String[] patterns) {
        this.tokens=tokens;
        this.users=users;
        this.json=json;
        this.access=access;
        this.presence=presence;
        this.origins=origins;
        this.patterns=patterns;
        this.heartbeatScheduler=new ThreadPoolTaskScheduler();
        this.heartbeatScheduler.setPoolSize(1);
        this.heartbeatScheduler.setThreadNamePrefix("ws-inbox-heartbeat-");
        this.heartbeatScheduler.setDaemon(true);
        this.heartbeatScheduler.initialize();
    }
    @PreDestroy void shutdownScheduler() { heartbeatScheduler.shutdown(); }
    @Override public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws/inbox").setAllowedOrigins(origins).setAllowedOriginPatterns(patterns);
    }
    @Override public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue")
                .setHeartbeatValue(new long[]{HEARTBEAT_MS, HEARTBEAT_MS})
                .setTaskScheduler(heartbeatScheduler);
    }
    @Override public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override public Message<?> preSend(Message<?> message, MessageChannel channel) {
                var h=MessageHeaderAccessor.getAccessor(message,StompHeaderAccessor.class);
                if (h==null || h.getCommand()==null) return message;
                switch(h.getCommand()) {
                    case CONNECT, STOMP -> {
                        String bearer=h.getFirstNativeHeader("Authorization");
                        if (bearer==null || !bearer.startsWith("Bearer ")) throw NetworkStore.denied();
                        String token=bearer.substring(7);
                        var claims=tokens.verifyToken(token);
                        var user=(AuthenticatedUser)users.loadUserBySupabaseId(claims.getSubject());
                        if (!user.isAccountNonLocked() || !access.allowed(user)) throw NetworkStore.denied();
                        long expiry=expiry(token);
                        if (expiry<=Instant.now().getEpochSecond()) throw NetworkStore.denied();
                        expires.put(h.getSessionId(),expiry);
                        Principal principal=()->user.getId().toString();
                        h.setUser(principal);
                        presence.markConnected(user.getId(), h.getSessionId());
                    }
                    case SUBSCRIBE -> {
                        if (h.getUser()==null || !"/user/queue/inbox".equals(h.getDestination())) throw NetworkStore.denied();
                    }
                    case DISCONNECT -> {
                        presence.markDisconnected(h.getSessionId());
                    }
                    case UNSUBSCRIBE -> { }
                    default -> throw NetworkStore.denied();
                }
                return message;
            }
        });
    }

    // The Auth service above already verified this token; exp bounds its socket lifetime.
    private long expiry(String token) {
        try {
            return json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1])).path("exp").asLong(0);
        } catch (Exception invalid) { throw NetworkStore.denied(); }
    }

    @Override public void configureWebSocketTransport(WebSocketTransportRegistration transport) {
        transport.setTimeToFirstMessage(10000).addDecoratorFactory(delegate->new WebSocketHandlerDecorator(delegate) {
            @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sockets.put(session.getId(),session);
                super.afterConnectionEstablished(session);
            }
            @Override public void afterConnectionClosed(WebSocketSession session,CloseStatus status) throws Exception {
                sockets.remove(session.getId());
                expires.remove(session.getId());
                presence.markDisconnected(session.getId());
                super.afterConnectionClosed(session,status);
            }
        });
    }
    @Scheduled(fixedDelay=1000)
    void closeExpired() {
        long now=Instant.now().getEpochSecond();
        expires.forEach((id,expiration)->{
            WebSocketSession session=sockets.get(id);
            if (expiration<=now && session!=null && session.isOpen()) {
                try { session.close(CloseStatus.POLICY_VIOLATION); }
                catch (java.io.IOException ignored) { /* transport cleanup handles disconnected peers */ }
            }
        });
    }
}
