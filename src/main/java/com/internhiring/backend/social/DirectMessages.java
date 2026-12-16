package com.internhiring.backend.social;

import java.sql.Types;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DirectMessages {
    private static final int MAX_PINNED_CONVERSATIONS = 3;

    private final NetworkStore db;
    private final NetworkFeed feed;
    private final UserPresenceService presence;
    private final ApplicationEventPublisher events;

    private record ThreadRow(long id, long peerId, String name, String avatarUrl, boolean writable,
                             long unread, long lastId, long peerReadId,
                             boolean archived, boolean muted, LocalDateTime pinnedAt,
                             boolean markedUnread, LocalDateTime peerLastSeenAt) {}

    record Thread(long id, long peerId, String name, String avatarUrl, boolean writable,
                  long unread, long lastId, long peerReadId,
                  boolean archived, boolean muted, boolean pinned, LocalDateTime pinnedAt,
                  boolean markedUnread, boolean peerOnline, LocalDateTime peerLastSeenAt) {}

    record Attachment(String kind, String url, String fileName, String contentType, long sizeBytes) {}

    private record MessageRow(long id, long senderId, UUID clientMessageId, String body, boolean hidden,
                              LocalDateTime createdAt, String attachmentKind, String attachmentUrl,
                              String attachmentName, String attachmentContentType, Long attachmentSizeBytes,
                              Long sharedPostId, long likes, boolean liked) {
        Message toMessage(Map<Long, NetworkFeed.SharedPost> sharedPosts) {
            Attachment att = (!hidden && attachmentKind != null && attachmentUrl != null
                    && attachmentName != null && attachmentSizeBytes != null)
                    ? new Attachment(attachmentKind, attachmentUrl, attachmentName,
                            attachmentContentType != null ? attachmentContentType : "application/octet-stream",
                            attachmentSizeBytes)
                    : null;
            Long visibleSharedPostId = hidden ? null : sharedPostId;
            NetworkFeed.SharedPost sharedPost = visibleSharedPostId != null
                    ? sharedPosts.get(visibleSharedPostId)
                    : null;
            return new Message(id, senderId, clientMessageId, body, hidden, createdAt, att,
                    visibleSharedPostId, sharedPost, hidden ? 0L : likes, !hidden && liked);
        }
    }

    record Message(long id, long senderId, UUID clientMessageId, String body, boolean hidden, LocalDateTime createdAt,
                   Attachment attachment, Long sharedPostId, NetworkFeed.SharedPost sharedPost,
                   long likes, boolean liked) {}

    record Incoming(UUID clientMessageId, String body, Attachment attachment, Long sharedPostId) {}
    record Read(long messageId) {}
    record ToggleArchive(boolean archived) {}
    record ToggleMute(boolean muted) {}
    record TogglePin(boolean pinned) {}
    record ToggleReadState(boolean unread) {}
    record Changed(long viewer, long peer, long thread) {}
    private record MessageLookup(long conversationId, boolean hidden) {}

    private static final String THREADS = """
        select t.id, u.id as peer_id,
          trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,''))) as name,
          u.avatar_url, (coalesce(r.accepted,false) and not u.restricted and not u.deleted) as writable,
          (select count(*) from social.messages m where m.conversation_id=t.id and m.sender_id<>:viewer
           and m.id > greatest(case when t.low_id=:viewer then t.low_read else t.high_read end, coalesce(cs.cleared_before_id, 0))) as unread,
          coalesce((select max(m.id) from social.messages m where m.conversation_id=t.id
           and m.id > coalesce(cs.cleared_before_id, 0)), 0) as last_id,
          case when t.low_id=:viewer then t.high_read else t.low_read end as peer_read_id,
          coalesce(cs.archived, false) as archived,
          coalesce(cs.muted, false) as muted,
          cs.pinned_at,
          coalesce(cs.marked_unread, false) as marked_unread,
          up.last_seen_at as peer_last_seen_at
        from social.conversations t
        join users u on u.id=case when t.low_id=:viewer then t.high_id else t.low_id end
        left join social.connections r on r.low_id=t.low_id and r.high_id=t.high_id
        left join social.conversation_states cs on cs.conversation_id=t.id and cs.user_id=:viewer
        left join social.user_presence up on up.user_id=u.id
        where (t.low_id=:viewer or t.high_id=:viewer)
        """;

    private static final String MESSAGES = """
        select m.id, m.sender_id, m.client_message_id,
               case when m.hidden then '' else m.body end as body,
               m.hidden, m.created_at,
               case when m.hidden then null else m.attachment_kind end as attachment_kind,
               case when m.hidden then null else m.attachment_url end as attachment_url,
               case when m.hidden then null else m.attachment_name end as attachment_name,
               case when m.hidden then null else m.attachment_content_type end as attachment_content_type,
               case when m.hidden then null else m.attachment_size_bytes end as attachment_size_bytes,
               case when m.hidden then null else m.shared_post_id end as shared_post_id,
               (select count(*) from social.message_likes ml where ml.message_id=m.id) as likes,
               exists(select 1 from social.message_likes ml where ml.message_id=m.id and ml.user_id=:viewer) as liked
        from social.messages m where m.conversation_id=:thread
        """;

    private Thread toThread(ThreadRow row) {
        return new Thread(
                row.id(), row.peerId(), row.name(), row.avatarUrl(), row.writable(),
                row.unread(), row.lastId(), row.peerReadId(),
                row.archived(), row.muted(), row.pinnedAt() != null, row.pinnedAt(),
                row.markedUnread(), presence.isOnline(row.peerId()), row.peerLastSeenAt()
        );
    }

    List<Thread> inbox(long viewer) {
        List<ThreadRow> rows = db.rows(
                THREADS + " and not coalesce(cs.deleted, false)"
                        + " order by case when cs.pinned_at is not null and not coalesce(cs.archived, false) then 0 else 1 end asc,"
                        + " cs.pinned_at desc nulls last, last_id desc, t.id desc",
                Map.of("viewer", viewer), ThreadRow.class);
        return rows.stream().map(this::toThread).toList();
    }

    Thread thread(long viewer, long id) {
        ThreadRow row = db.one(THREADS + " and t.id=:id", Map.of("viewer", viewer, "id", id), ThreadRow.class);
        return toThread(row);
    }

    @Transactional
    Thread open(long viewer, long peer) {
        db.lockPair(viewer, peer);
        if (!db.connected(viewer, peer)) throw denied();
        var args = Map.of("lo", Math.min(viewer, peer), "hi", Math.max(viewer, peer));
        var ids = db.rows("select id from social.conversations where low_id=:lo and high_id=:hi", args, Long.class);
        long id = ids.isEmpty()
                ? db.insert("insert into social.conversations(low_id,high_id) values(:lo,:hi)", args)
                : ids.getFirst();
        ensureStateRow(id, viewer);
        db.update("update social.conversation_states set deleted=false where conversation_id=:thread and user_id=:user",
                Map.of("thread", id, "user", viewer));
        presence.touchLastSeen(viewer);
        return thread(viewer, id);
    }

    List<Message> history(long viewer, long id, Long cursor, Long after) {
        thread(viewer, id);
        if (after != null && cursor != null) throw new IllegalArgumentException("social.invalidFilter");
        long clearedBefore = clearedBeforeId(id, viewer);
        List<MessageRow> rows = after != null
                ? db.rows(MESSAGES + " and m.id>:cleared and m.id>:cursor order by m.id limit 25",
                        Map.of("viewer", viewer, "thread", id, "cleared", clearedBefore, "cursor", after), MessageRow.class)
                : db.rows(MESSAGES + " and m.id>:cleared and m.id<:cursor order by m.id desc limit 25",
                        Map.of("viewer", viewer, "thread", id, "cleared", clearedBefore, "cursor", before(cursor)), MessageRow.class);
        return hydrateMessages(viewer, rows);
    }

    @Transactional
    Message send(long viewer, long id, Incoming input) {
        long peer = thread(viewer, id).peerId();
        db.lockPair(viewer, peer);
        if (!db.connected(viewer, peer)) throw denied();
        if (input.clientMessageId() == null) throw new IllegalArgumentException("social.invalidText");
        Attachment attachment = validateAttachment(input.attachment());
        Long resolvedSharedPostId = input.sharedPostId() != null
                ? feed.resolveShareTarget(viewer, input.sharedPostId()).id()
                : null;
        String body = normalizeMessageBody(input.body(), attachment != null || resolvedSharedPostId != null);

        var lookup = Map.of("viewer", viewer, "sender", viewer, "thread", id, "client", input.clientMessageId());
        var existing = db.rows(MESSAGES + " and m.sender_id=:sender and m.client_message_id=:client", lookup, MessageRow.class);
        if (!existing.isEmpty()) return hydrateMessages(viewer, existing).getFirst();

        Map<String, Object> args = new HashMap<>();
        args.put("thread", id);
        args.put("sender", viewer);
        args.put("client", input.clientMessageId());
        args.put("body", body);
        args.put("attKind", new SqlParameterValue(Types.VARCHAR, attachment != null ? attachment.kind() : null));
        args.put("attUrl", new SqlParameterValue(Types.VARCHAR, attachment != null ? attachment.url() : null));
        args.put("attName", new SqlParameterValue(Types.VARCHAR, attachment != null ? attachment.fileName() : null));
        args.put("attType", new SqlParameterValue(Types.VARCHAR, attachment != null ? attachment.contentType() : null));
        args.put("attSize", new SqlParameterValue(Types.BIGINT, attachment != null ? attachment.sizeBytes() : null));
        args.put("sharedPostId", new SqlParameterValue(Types.BIGINT, resolvedSharedPostId));

        long key = db.insert("""
                insert into social.messages(
                    conversation_id,sender_id,client_message_id,body,
                    attachment_kind,attachment_url,attachment_name,attachment_content_type,attachment_size_bytes,
                    shared_post_id
                ) values(
                    :thread,:sender,:client,:body,
                    :attKind,:attUrl,:attName,:attType,:attSize,
                    :sharedPostId
                )
                """, args);

        ensureStateRow(id, viewer);
        db.update("update social.conversation_states set deleted=false, marked_unread=false where conversation_id=:thread and user_id=:user",
                Map.of("thread", id, "user", viewer));
        // If peer had deleted the conversation previously, bring it back for the new incoming message (keeping prior cleared_before_id).
        db.update("update social.conversation_states set deleted=false where conversation_id=:thread and user_id=:user",
                Map.of("thread", id, "user", peer));
        presence.touchLastSeen(viewer);

        events.publishEvent(new Changed(viewer, peer, id));
        MessageRow saved = db.one(MESSAGES + " and m.id=:key",
                Map.of("viewer", viewer, "thread", id, "key", key), MessageRow.class);
        return hydrateMessages(viewer, List.of(saved)).getFirst();
    }

    @Transactional
    void read(long viewer, long id, long message) {
        var thread = thread(viewer, id);
        var args = Map.of("thread", id, "message", message);
        if (!db.exists("select 1 from social.messages where conversation_id=:thread and id=:message", args)) throw missing();
        String column = viewer < thread.peerId() ? "low_read" : "high_read";
        int updatedRead = db.update(
                "update social.conversations set " + column + "=:message where id=:thread and " + column + "<:message",
                args);
        int clearedMark = db.update(
                "update social.conversation_states set marked_unread=false where conversation_id=:thread and user_id=:viewer and marked_unread=true",
                Map.of("thread", id, "viewer", viewer));
        if (updatedRead > 0 || clearedMark > 0) {
            events.publishEvent(new Changed(viewer, thread.peerId(), id));
        }
    }

    @Transactional
    Thread setReadState(long viewer, long id, boolean unread) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        var thread = thread(viewer, id);
        ensureStateRow(id, viewer);
        if (unread) {
            db.update("update social.conversation_states set marked_unread=true where conversation_id=:thread and user_id=:viewer",
                    Map.of("thread", id, "viewer", viewer));
            events.publishEvent(new Changed(viewer, viewer, id));
        } else {
            db.update("update social.conversation_states set marked_unread=false where conversation_id=:thread and user_id=:viewer",
                    Map.of("thread", id, "viewer", viewer));
            long maxId = maxMessageId(id);
            if (maxId > 0) {
                String column = viewer < thread.peerId() ? "low_read" : "high_read";
                db.update("update social.conversations set " + column + "=:maxId where id=:thread and " + column + "<:maxId",
                        Map.of("thread", id, "maxId", maxId));
            }
            events.publishEvent(new Changed(viewer, thread.peerId(), id));
        }
        return thread(viewer, id);
    }

    @Transactional
    Thread setArchived(long viewer, long id, boolean archived) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        thread(viewer, id);
        ensureStateRow(id, viewer);
        if (archived) {
            db.update("""
                    update social.conversation_states
                    set archived=true, pinned_at=null, deleted=false
                    where conversation_id=:thread and user_id=:viewer
                    """, Map.of("thread", id, "viewer", viewer));
        } else {
            db.update("""
                    update social.conversation_states
                    set archived=false, deleted=false
                    where conversation_id=:thread and user_id=:viewer
                    """, Map.of("thread", id, "viewer", viewer));
        }
        events.publishEvent(new Changed(viewer, viewer, id));
        return thread(viewer, id);
    }

    @Transactional
    Thread setMuted(long viewer, long id, boolean muted) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        thread(viewer, id);
        ensureStateRow(id, viewer);
        db.update("update social.conversation_states set muted=:muted where conversation_id=:thread and user_id=:viewer",
                Map.of("thread", id, "viewer", viewer, "muted", muted));
        events.publishEvent(new Changed(viewer, viewer, id));
        return thread(viewer, id);
    }

    @Transactional
    Thread setPinned(long viewer, long id, boolean pinned) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        thread(viewer, id);
        ensureStateRow(id, viewer);
        if (pinned) {
            long pinnedOthers = db.one("""
                    select count(*) from social.conversation_states
                    where user_id=:viewer and not deleted and not archived
                      and pinned_at is not null and conversation_id<>:thread
                    """, Map.of("viewer", viewer, "thread", id), Long.class);
            if (pinnedOthers >= MAX_PINNED_CONVERSATIONS) {
                throw new IllegalArgumentException("social.maxPinnedConversations");
            }
            db.update("""
                    update social.conversation_states
                    set pinned_at=:now, archived=false, deleted=false
                    where conversation_id=:thread and user_id=:viewer
                    """, Map.of("thread", id, "viewer", viewer, "now", LocalDateTime.now()));
        } else {
            db.update("update social.conversation_states set pinned_at=null where conversation_id=:thread and user_id=:viewer",
                    Map.of("thread", id, "viewer", viewer));
        }
        events.publishEvent(new Changed(viewer, viewer, id));
        return thread(viewer, id);
    }

    @Transactional
    void deleteConversation(long viewer, long id) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        var thread = thread(viewer, id);
        long maxId = maxMessageId(id);
        ensureStateRow(id, viewer);
        db.update("""
                update social.conversation_states
                set deleted=true, archived=false, pinned_at=null, marked_unread=false,
                    cleared_before_id=greatest(cleared_before_id, :maxId)
                where conversation_id=:thread and user_id=:viewer
                """, Map.of("thread", id, "viewer", viewer, "maxId", maxId));
        if (maxId > 0) {
            String column = viewer < thread.peerId() ? "low_read" : "high_read";
            db.update("update social.conversations set " + column + "=:maxId where id=:thread and " + column + "<:maxId",
                    Map.of("thread", id, "maxId", maxId));
        }
        events.publishEvent(new Changed(viewer, viewer, id));
    }

    @Transactional
    void likeMessage(long viewer, long messageId, boolean on) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        MessageLookup msg = db.one("select conversation_id, hidden from social.messages where id=:msg",
                Map.of("msg", messageId), MessageLookup.class);
        if (msg.hidden()) throw missing();
        Thread t = thread(viewer, msg.conversationId());
        if (messageId <= clearedBeforeId(msg.conversationId(), viewer)) throw missing();

        var args = Map.of("msg", messageId, "viewer", viewer);
        if (!on) {
            db.update("delete from social.message_likes where message_id=:msg and user_id=:viewer", args);
        } else if (!db.exists("select 1 from social.message_likes where message_id=:msg and user_id=:viewer", args)) {
            db.update("insert into social.message_likes(message_id,user_id) values(:msg,:viewer)", args);
        }
        events.publishEvent(new Changed(viewer, t.peerId(), msg.conversationId()));
    }

    private void ensureStateRow(long conversationId, long userId) {
        var args = Map.of("thread", conversationId, "user", userId);
        if (!db.exists("select 1 from social.conversation_states where conversation_id=:thread and user_id=:user", args)) {
            db.update("insert into social.conversation_states(conversation_id,user_id) values(:thread,:user)", args);
        }
    }

    private long clearedBeforeId(long conversationId, long userId) {
        List<Long> rows = db.rows(
                "select cleared_before_id from social.conversation_states where conversation_id=:thread and user_id=:user",
                Map.of("thread", conversationId, "user", userId), Long.class);
        return rows.isEmpty() || rows.getFirst() == null ? 0L : rows.getFirst();
    }

    private long maxMessageId(long conversationId) {
        return db.one("select coalesce(max(id), 0) from social.messages where conversation_id=:thread",
                Map.of("thread", conversationId), Long.class);
    }

    private List<Message> hydrateMessages(long viewer, List<MessageRow> rows) {
        if (rows.isEmpty()) return List.of();
        List<Long> sharedPostIds = rows.stream()
                .filter(r -> !r.hidden() && r.sharedPostId() != null)
                .map(MessageRow::sharedPostId)
                .distinct()
                .toList();
        Map<Long, NetworkFeed.SharedPost> sharedPosts = feed.hydrateSharedPosts(viewer, sharedPostIds);
        return rows.stream().map(r -> r.toMessage(sharedPosts)).toList();
    }

    private static String normalizeMessageBody(String raw, boolean hasAttachment) {
        String stripped = raw == null ? "" : raw.strip();
        if (stripped.length() > 4000) throw new IllegalArgumentException("social.invalidText");
        if (stripped.isEmpty() && !hasAttachment) throw new IllegalArgumentException("social.invalidText");
        return stripped;
    }

    private static Attachment validateAttachment(Attachment raw) {
        if (raw == null) return null;
        String kind = SocialMediaService.normalizeMessageKind(raw.kind());
        SocialMediaService.validateMessageAttachmentSize(raw.sizeBytes());
        String url = raw.url() == null ? "" : raw.url().trim();
        if (url.isEmpty() || url.length() > 2000 || !SocialMediaService.isSafeAttachmentUrl(url)) {
            throw new IllegalArgumentException("social.invalidAttachment");
        }
        String fileName = raw.fileName() == null ? "" : raw.fileName().trim();
        if (fileName.isEmpty() || fileName.length() > 255) {
            throw new IllegalArgumentException("social.invalidAttachment");
        }
        String contentType = (raw.contentType() == null || raw.contentType().isBlank())
                ? "application/octet-stream"
                : raw.contentType().trim();
        if (contentType.length() > 150) contentType = contentType.substring(0, 150);
        return new Attachment(kind, url, fileName, contentType, raw.sizeBytes());
    }
}
