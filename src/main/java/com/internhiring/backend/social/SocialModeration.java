package com.internhiring.backend.social;

import com.internhiring.backend.entity.AuditAction;
import com.internhiring.backend.entity.AuditTargetType;
import com.internhiring.backend.service.AuditLogService;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
class SocialModeration {
    private final NetworkStore db;
    private final NetworkFeed feed;
    private final DirectMessages messages;
    private final AuditLogService auditLogService;
    private final org.springframework.context.ApplicationEventPublisher events;

    enum Kind {
        POST("posts"), COMMENT("comments"), MESSAGE("messages");
        final String table;
        Kind(String table) { this.table=table; }
    }
    record NewReport(Kind kind,long targetId,String reason) {}
    record Report(long id,Kind kind,long targetId,String reason,String body,String decision,Long reviewedBy,LocalDateTime reviewedAt) {}
    record ReportStats(long pending,long hidden,long dismissed) {}

    @Transactional
    void report(long viewer,NewReport input) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        if (input.kind()==null) throw new IllegalArgumentException("social.invalidFilter");
        var args=Map.of("viewer",viewer,"target",input.targetId(),"reason",text(input.reason(),500),"kind",input.kind().name());
        switch(input.kind()) {
            case POST -> feed.post(viewer,input.targetId());
            case COMMENT -> {
                long post=db.one("select c.post_id from social.comments c where c.id=:target and not c.hidden and "+visibleAuthor("c.author_id"),args,Long.class);
                feed.post(viewer,post);
            }
            case MESSAGE -> {
                long thread=db.one("select conversation_id from social.messages where id=:target and not hidden",args,Long.class);
                messages.thread(viewer,thread);
            }
        }
        if (!db.exists("select 1 from social.reports where reporter_id=:viewer and kind=:kind and target_id=:target",args))
            db.insert("insert into social.reports(reporter_id,kind,target_id,reason) values(:viewer,:kind,:target,:reason)",args);
    }

    ReportStats stats() {
        return db.one("""
            select count(case when decision is null then 1 end) as pending,
                   count(case when decision='HIDDEN' then 1 end) as hidden,
                   count(case when decision='DISMISSED' then 1 end) as dismissed
            from social.reports
            """, Map.of(), ReportStats.class);
    }

    List<Report> list(boolean reviewed, Long cursor) {
        return db.rows("""
            select r.id,r.kind,r.target_id,r.reason,
                   coalesce(p.body,c.body,nullif(m.body,''),m.attachment_name,
                            case when m.shared_post_id is not null then concat('Shared post #', cast(m.shared_post_id as varchar)) else null end,
                            m.body) as body,
                   r.decision,r.reviewed_by,r.reviewed_at
            from social.reports r
            left join social.posts p on r.kind='POST' and p.id=r.target_id
            left join social.comments c on r.kind='COMMENT' and c.id=r.target_id
            left join social.messages m on r.kind='MESSAGE' and m.id=r.target_id
            where r.id<:before and
            """+(reviewed ? "r.decision is not null" : "r.decision is null")+" order by r.id desc limit 25",
            Map.of("before",before(cursor)),Report.class);
    }

    record Target(Kind kind,long targetId) {}
    @Transactional
    void review(long viewer,long id,boolean hide) {
        var args=Map.of("viewer",viewer,"id",id,"decision",hide ? "HIDDEN" : "DISMISSED");
        var target=db.one("select kind,target_id from social.reports where id=:id and decision is null for update",args,Target.class);
        if (hide) {
            db.update("update social."+target.kind().table+" set hidden=true where id=:target",Map.of("target",target.targetId()));
            if (target.kind()==Kind.MESSAGE) {
                db.rows("""
                    select t.low_id as viewer,t.high_id as peer,t.id as thread from social.conversations t
                    join social.messages m on m.conversation_id=t.id where m.id=:target
                    """,Map.of("target",target.targetId()),DirectMessages.Changed.class).forEach(events::publishEvent);
            }
            // Resolve all pending reports targeting the same hidden item so duplicate reports do not remain open.
            db.update("""
                update social.reports set decision=:decision,reviewed_by=:viewer,reviewed_at=current_timestamp
                where kind=:kind and target_id=:target and decision is null
                """,Map.of("decision","HIDDEN","viewer",viewer,"kind",target.kind().name(),"target",target.targetId()));
        } else {
            // The decision, reviewer and timestamp form the immutable moderation history.
            db.update("update social.reports set decision=:decision,reviewed_by=:viewer,reviewed_at=current_timestamp where id=:id",args);
        }
        auditLogService.record(
                hide ? AuditAction.SOCIAL_REPORT_HIDDEN : AuditAction.SOCIAL_REPORT_DISMISSED,
                AuditTargetType.SOCIAL_REPORT,
                id,
                (hide ? "Hid reported " : "Dismissed report for ") + target.kind().name().toLowerCase(Locale.ROOT) + " #" + target.targetId(),
                Map.of(
                        "kind", target.kind().name(),
                        "targetId", Long.toString(target.targetId()),
                        "decision", hide ? "HIDDEN" : "DISMISSED"
                )
        );
    }
}
