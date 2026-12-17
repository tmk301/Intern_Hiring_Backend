package com.internhiring.backend.social;

import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class NetworkDirectory {
    private final NetworkStore db;
    record Profile(long id, String name, String avatarUrl, String themeColor, boolean isMember,
                   String role, Long companyId, String company, String relation) {}
    record ProfileCounts(long all, long incoming, long outgoing, long connected, long blocked) {}
    record ProfilePage(List<Profile> items, long totalElements, int page, int totalPages) {}

    private static final String SELECT = """
        select u.id, trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,''))) as name,
            u.avatar_url, u.theme_color,
            ((u.member_expire_at is not null and u.member_expire_at > current_timestamp)
              or (u.member_expire_at is null and u.is_member)) as is_member,
            cast(u.role as varchar) as role, c.id as company_id, c.company_display_name as company,
            case when u.id=:viewer then 'SELF' when r.accepted then 'CONNECTED'
                 when r.requested_by=:viewer then 'OUTGOING' when r.requested_by is not null then 'INCOMING'
                 else 'NONE' end as relation
        from users u
        left join companies c on c.recruiter_id=u.id and u.role='RECRUITER'
        left join social.connections r on r.low_id=least(u.id,:viewer) and r.high_id=greatest(u.id,:viewer)
        where not u.restricted and not u.deleted and
        """ + unblocked("u.id");

    ProfileCounts counts(long viewer) {
        String baseWhere = """
                from users u
                left join social.connections r on r.low_id=least(u.id,:viewer) and r.high_id=greatest(u.id,:viewer)
                where not u.restricted and not u.deleted and u.id<>:viewer and %s
                """.formatted(unblocked("u.id"));
        var args = Map.<String, Object>of("viewer", viewer);
        long all = db.one("select count(*) " + baseWhere, args, Long.class);
        long incoming = db.one("select count(*) " + baseWhere + " and not r.accepted and r.requested_by=u.id", args, Long.class);
        long outgoing = db.one("select count(*) " + baseWhere + " and not r.accepted and r.requested_by=:viewer", args, Long.class);
        long connected = db.one("select count(*) " + baseWhere + " and r.accepted", args, Long.class);
        long blocked = db.one(
                "select count(*) from social.blocks b join users u on u.id=b.target_id where b.actor_id=:viewer",
                args, Long.class);
        return new ProfileCounts(all, incoming, outgoing, connected, blocked);
    }

    Profile profile(long viewer, long id) {
        return db.one(SELECT+" and u.id=:id",
                Map.of("viewer",viewer,"id",id),Profile.class);
    }

    private String filterPredicate(String filter) {
        return switch (filter) {
            case "all" -> "true";
            case "incoming" -> "not r.accepted and r.requested_by=u.id";
            case "outgoing" -> "not r.accepted and r.requested_by=:viewer";
            case "connected" -> "r.accepted";
            default -> throw new IllegalArgumentException("social.invalidFilter");
        };
    }

    private static final String SEARCH = """
             and lower(concat(concat(coalesce(u.first_name,''),' '),concat(coalesce(u.last_name,''),
                     concat(' ',coalesce(c.company_display_name,''))))) like :search escape '!'
            """;

    private String searchPattern(String search) {
        return "%" + search.strip().toLowerCase(Locale.ROOT)
                .replace("!","!!").replace("%","!%").replace("_","!_") + "%";
    }

    List<Profile> people(long viewer, String filter, String search, Long before) {
        String predicate = filterPredicate(filter);
        return db.rows(SELECT + " and u.id<>:viewer and u.id<:before and " + predicate + " " + SEARCH
                + " order by u.id desc limit 25",
                Map.of("viewer",viewer,"before",before(before),"search",searchPattern(search)),Profile.class);
    }

    ProfilePage peoplePage(long viewer, String filter, String search, int page, int size) {
        if (page < 1 || size < 1 || size > 20) throw new IllegalArgumentException("social.invalidPage");
        String where = " and u.id<>:viewer and " + filterPredicate(filter) + " " + SEARCH;
        String from = SELECT.substring(SELECT.indexOf("from users u"));
        var params = new HashMap<String, Object>();
        params.put("viewer", viewer);
        params.put("search", searchPattern(search));
        long total = db.one("select count(*) " + from + where, params, Long.class);
        int totalPages = (int) Math.max(1, (total + size - 1) / size);
        int safePage = Math.min(page, totalPages);
        params.put("size", size);
        params.put("offset", (long) (safePage - 1) * size);
        List<Profile> items = db.rows(SELECT + where + " order by u.id desc limit :size offset :offset", params, Profile.class);
        return new ProfilePage(items, total, safePage, totalPages);
    }

    @Transactional
    void connection(long viewer, long peer, String action) {
        db.lockPair(viewer,peer);
        Profile other=profile(viewer,peer);
        var args=Map.of("lo",Math.min(viewer,peer),"hi",Math.max(viewer,peer),"viewer",viewer);
        switch (action) {
            case "invite" -> {
                if (other.relation().equals("OUTGOING")) return;
                if (other.relation().equals("INCOMING")) {
                    db.update("update social.connections set accepted=true where low_id=:lo and high_id=:hi",args);
                    notice(viewer,peer,"SOCIAL_ACCEPT",viewer);
                    return;
                }
                if (!other.relation().equals("NONE")) throw denied();
                db.update("insert into social.connections(low_id,high_id,requested_by) values (:lo,:hi,:viewer)",args);
                notice(viewer,peer,"SOCIAL_INVITE",viewer);
            }
            case "accept" -> {
                if (!other.relation().equals("INCOMING")) throw denied();
                db.update("update social.connections set accepted=true where low_id=:lo and high_id=:hi",args);
                notice(viewer,peer,"SOCIAL_ACCEPT",viewer);
            }
            case "remove" -> db.update("delete from social.connections where low_id=:lo and high_id=:hi",args);
            default -> throw new IllegalArgumentException("social.invalidAction");
        }
    }

    @Transactional
    void block(long viewer,long peer, boolean enabled) {
        db.lockPair(viewer,peer);
        var args=Map.of("viewer",viewer,"peer",peer);
        if (!enabled) {
            db.update("delete from social.blocks where actor_id=:viewer and target_id=:peer",args);
            return;
        }
        db.requireActiveUser(peer);
        if (db.exists("select 1 from social.blocks where actor_id=:viewer and target_id=:peer",args)) return;
        db.update("insert into social.blocks(actor_id,target_id) values (:viewer,:peer)",args);
        db.update("delete from social.connections where low_id=least(cast(:viewer as bigint),:peer) and high_id=greatest(cast(:viewer as bigint),:peer)",args);
        db.update("""
            delete from notifications where id in (select notification_id from social.notice_actors
            where (actor_id=:viewer and recipient_id=:peer) or (actor_id=:peer and recipient_id=:viewer))
            """,args);
    }

    record Blocked(long id, String name) {}
    List<Blocked> blocked(long viewer) {
        return db.rows("""
            select u.id, trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,''))) as name
            from social.blocks b join users u on u.id=b.target_id where b.actor_id=:viewer order by u.id desc
            """,Map.of("viewer",viewer),Blocked.class);
    }

    void notice(long sender,long recipient,String type,long target) {
        if (sender==recipient) return;
        long id=db.insert("""
            insert into notifications(user_id,title,message,type,is_read,created_at)
            values(:recipient,:type,:target,:type,false,current_timestamp)
            """,Map.of("recipient",recipient,"type",type,"target",Long.toString(target)));
        db.update("insert into social.notice_actors(notification_id,actor_id,recipient_id) values(:id,:actor,:recipient)",
                Map.of("id",id,"actor",sender,"recipient",recipient));
    }
}
