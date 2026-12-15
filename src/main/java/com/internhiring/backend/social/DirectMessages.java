package com.internhiring.backend.social;

import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DirectMessages {
    private final NetworkStore db;
    private final ApplicationEventPublisher events;
    record Thread(long id,long peerId,String name,String avatarUrl,boolean writable,long unread,long lastId) {}
    record Message(long id,long senderId,UUID clientMessageId,String body,boolean hidden,LocalDateTime createdAt) {}
    record Incoming(UUID clientMessageId,String body) {}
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
        select id,sender_id,client_message_id,case when hidden then '' else body end as body,hidden,created_at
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
        if (after!=null) return db.rows(MESSAGES+" and id>:cursor order by id limit 25",Map.of("thread",id,"cursor",after),Message.class);
        return db.rows(MESSAGES+" and id<:cursor order by id desc limit 25",Map.of("thread",id,"cursor",before(cursor)),Message.class);
    }

    @Transactional
    Message send(long viewer,long id,Incoming input) {
        long peer=thread(viewer,id).peerId();
        db.lockPair(viewer,peer);
        if (!db.connected(viewer,peer)) throw denied();
        if (input.clientMessageId()==null) throw new IllegalArgumentException("social.invalidText");
        var args=Map.of("sender",viewer,"thread",id,"client",input.clientMessageId(),"body",text(input.body(),4000));
        var existing=db.rows(MESSAGES+" and sender_id=:sender and client_message_id=:client",args,Message.class);
        if (!existing.isEmpty()) return existing.getFirst();
        long key=db.insert("insert into social.messages(conversation_id,sender_id,client_message_id,body) values(:thread,:sender,:client,:body)",args);
        events.publishEvent(new Changed(viewer,peer,id));
        return db.one(MESSAGES+" and id=:key",Map.of("thread",id,"key",key),Message.class);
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
}
