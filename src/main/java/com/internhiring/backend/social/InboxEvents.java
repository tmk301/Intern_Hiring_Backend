package com.internhiring.backend.social;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
class InboxEvents {
    private final SimpMessagingTemplate sockets;

    @TransactionalEventListener
    void committed(DirectMessages.Changed change) {
        var hint = Map.of("conversationId", change.thread());
        sockets.convertAndSendToUser(Long.toString(change.viewer()), "/queue/inbox", hint);
        if (change.peer() != change.viewer()) {
            sockets.convertAndSendToUser(Long.toString(change.peer()), "/queue/inbox", hint);
        }
    }

    @EventListener
    void presenceChanged(UserPresenceService.PresenceChanged change) {
        var hint = Map.of("type", "presence", "userId", change.userId());
        for (Long peerId : change.peerIds()) {
            if (peerId != null && peerId != change.userId()) {
                sockets.convertAndSendToUser(Long.toString(peerId), "/queue/inbox", hint);
            }
        }
    }
}
