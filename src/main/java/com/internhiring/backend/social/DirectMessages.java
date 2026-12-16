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
    private final NetworkStore db;
    private final NetworkFeed feed;
    private final ApplicationEventPublisher events;

    record Thread(long id,long peerId,String name,String avatarUrl,boolean writable,long unread,long lastId) {}
    record Attachment(String kind, String url, String fileName, String contentType, long sizeBytes) {}
    private record MessageRow(long id, long senderId, UUID clientMessageId, String body, boolean hidden,
                              LocalDateTime createdAt, String attachmentKind, String attachmentUrl,
                              String attachmentName, String attachmentContentType, Long attachmentSizeBytes,
                              Long sharedPostId) {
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
            return new Message(id, senderId, clientMessageId, body, hidden, createdAt, att, visibleSharedPostId, sharedPost);
        }
    }
    record Message(long id,long senderId,UUID clientMessageId,String body,boolean hidden,LocalDateTime createdAt,
                   Attachment attachment, Long sharedPostId, NetworkFeed.SharedPost sharedPost) {}
    record Incoming(UUID clientMessageId,String body,Attachment attachment,Long sharedPostId) {}
    record Read(long messageId) {}
    record Changed(long viewer,long peer,long thread) {}
    private static final String THREADS = """
        select t.id,u.id as peer_id,trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,''))) as name,
          u.avatar_url,(coalesce(r.accepted,false) and not u.restricted and not u.deleted) as writable,
          (select count(*) from social.messages m where m.conversation_id=t.id and m.sender_id<>:viewer
           and m.id>case when t.low_id=:viewer then t.low_read else t.high_read end) as unread,
          coalesce((select max(m.id) from social.messages m where m.conversation_id=t.id),0) as last_id
        from social.conversations t join users u on u.id=case when t.low_id=:viewer then t.high_id else t.low_id end
        left join social.connections r on r.low_id=t.low_id and r.high_id=t.high_id
        where (t.low_id=:viewer or t.high_id=:viewer)
        """;
    private static final String MESSAGES = """
        select id,sender_id,client_message_id,
               case when hidden then '' else body end as body,
               hidden,created_at,
               case when hidden then null else attachment_kind end as attachment_kind,
               case when hidden then null else attachment_url end as attachment_url,
               case when hidden then null else attachment_name end as attachment_name,
               case when hidden then null else attachment_content_type end as attachment_content_type,
               case when hidden then null else attachment_size_bytes end as attachment_size_bytes,
               case when hidden then null else shared_post_id end as shared_post_id
        from social.messages where conversation_id=:thread
        """;
    List<Thread> inbox(long viewer) {
        return db.rows(THREADS+" order by last_id desc,t.id desc",Map.of("viewer",viewer),Thread.class);
    }
    Thread thread(long viewer,long id) {
        return db.one(THREADS+" and t.id=:id",Map.of("viewer",viewer,"id",id),Thread.class);
    }

    @Transactional
    Thread open(long viewer,long peer) {
        db.lockPair(viewer,peer);
        if (!db.connected(viewer,peer)) throw denied();
        var args=Map.of("lo",Math.min(viewer,peer),"hi",Math.max(viewer,peer));
        var ids=db.rows("select id from social.conversations where low_id=:lo and high_id=:hi",args,Long.class);
        long id=ids.isEmpty() ? db.insert("insert into social.conversations(low_id,high_id) values(:lo,:hi)",args) : ids.getFirst();
        return thread(viewer,id);
    }

    List<Message> history(long viewer,long id,Long cursor,Long after) {
        thread(viewer,id);
        if (after!=null && cursor!=null) throw new IllegalArgumentException("social.invalidFilter");
        List<MessageRow> rows = after!=null
                ? db.rows(MESSAGES+" and id>:cursor order by id limit 25",Map.of("thread",id,"cursor",after),MessageRow.class)
                : db.rows(MESSAGES+" and id<:cursor order by id desc limit 25",Map.of("thread",id,"cursor",before(cursor)),MessageRow.class);
        return hydrateMessages(viewer, rows);
    }

    @Transactional
    Message send(long viewer,long id,Incoming input) {
        long peer=thread(viewer,id).peerId();
        db.lockPair(viewer,peer);
        if (!db.connected(viewer,peer)) throw denied();
        if (input.clientMessageId()==null) throw new IllegalArgumentException("social.invalidText");
        Attachment attachment = validateAttachment(input.attachment());
        Long resolvedSharedPostId = input.sharedPostId() != null
                ? feed.resolveShareTarget(viewer, input.sharedPostId()).id()
                : null;
        String body = normalizeMessageBody(input.body(), attachment != null || resolvedSharedPostId != null);

        var lookup = Map.of("sender", viewer, "thread", id, "client", input.clientMessageId());
        var existing = db.rows(MESSAGES+" and sender_id=:sender and client_message_id=:client", lookup, MessageRow.class);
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
        events.publishEvent(new Changed(viewer,peer,id));
        MessageRow saved = db.one(MESSAGES+" and id=:key",Map.of("thread",id,"key",key),MessageRow.class);
        return hydrateMessages(viewer, List.of(saved)).getFirst();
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

    @Transactional
    void read(long viewer,long id,long message) {
        var thread=thread(viewer,id);
        var args=Map.of("thread",id,"message",message);
        if (!db.exists("select 1 from social.messages where conversation_id=:thread and id=:message",args)) throw missing();
        String column=viewer<thread.peerId() ? "low_read" : "high_read";
        if (db.update("update social.conversations set "+column+"=:message where id=:thread and "+column+"<:message",args)>0)
            events.publishEvent(new Changed(viewer,viewer,id));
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
