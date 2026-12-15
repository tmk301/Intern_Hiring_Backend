package com.internhiring.backend.social;

import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import com.internhiring.backend.exception.ResourceNotFoundException;
import org.springframework.security.access.AccessDeniedException;

@Repository
@RequiredArgsConstructor
class NetworkStore {
    private final JdbcClient jdbc;
    static final int PAGE_SIZE = 25;

    <T> List<T> rows(String sql, Map<String, ?> args, Class<T> type) {
        return jdbc.sql(sql).params(args).query(type).list();
    }

    <T> T one(String sql, Map<String, ?> args, Class<T> type) {
        return jdbc.sql(sql).params(args).query(type).optional().orElseThrow(NetworkStore::missing);
    }

    boolean exists(String sql, Map<String, ?> args) {
        return jdbc.sql("select exists (" + sql + ")").params(args).query(Boolean.class).single();
    }

    int update(String sql, Map<String, ?> args) {
        return jdbc.sql(sql).params(args).update();
    }

    long insert(String sql, Map<String, ?> args) {
        var key = new GeneratedKeyHolder();
        jdbc.sql(sql).params(args).update(key, "id");
        return Objects.requireNonNull(key.getKey()).longValue();
    }

    static ResourceNotFoundException missing() { return new ResourceNotFoundException("social.unavailable"); }
    static AccessDeniedException denied() { return new AccessDeniedException("social.denied"); }

    static long before(Long cursor) { return cursor == null ? Long.MAX_VALUE : cursor; }

    static String text(String value, int max) {
        if (value == null || value.isBlank() || value.strip().length() > max)
            throw new IllegalArgumentException("social.invalidText");
        return value.strip();
    }

    // Expressions passed here are internal column names or named JDBC parameters.
    static String visibleAuthor(String author) {
        return "exists (select 1 from users visible_user where visible_user.id = " + author
                + " and not visible_user.restricted and not visible_user.deleted) and " + unblocked(author);
    }

    static String unblocked(String author) {
        return "not exists (select 1 from social.blocks b where "
                + "(b.actor_id=:viewer and b.target_id=" + author + ") or "
                + "(b.target_id=:viewer and b.actor_id=" + author + "))";
    }

    void requireMember(long id) {
        if (!exists("select 1 from users u where u.id=:id and not u.restricted and not u.deleted",Map.of("id",id)))
            throw denied();
        if (!exists("select 1 from social.profiles where user_id=:id",Map.of("id",id)))
            update("insert into social.profiles(user_id,headline,bio) values(:id,'','')",Map.of("id",id));
    }

    void lockUser(long id) {
        one("select id from users where id=:id for update",Map.of("id",id),Long.class);
    }

    void lockPair(long actor, long peer) {
        if (actor == peer) throw new IllegalArgumentException("social.invalidPeer");
        lockUser(Math.min(actor,peer));
        lockUser(Math.max(actor,peer));
        requireMember(actor);
    }

    boolean connected(long viewer, long peer) {
        return exists("""
                select 1 from social.connections r join users u on u.id=:peer
                where r.low_id=least(cast(:viewer as bigint),:peer) and r.high_id=greatest(cast(:viewer as bigint),:peer)
                and r.accepted and not u.restricted and not u.deleted
                """,Map.of("viewer",viewer,"peer",peer));
    }
}
