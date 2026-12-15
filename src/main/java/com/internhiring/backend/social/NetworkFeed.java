package com.internhiring.backend.social;

import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class NetworkFeed {
    private final NetworkStore db;
    private final NetworkDirectory directory;

    record Post(long id, long authorId, String name, String avatarUrl, String headline, String body,
                LocalDateTime createdAt, boolean sharedJob, Long jobId, String jobTitle, String company,
                long likes, boolean liked, long comments) {}
    record Comment(long id, long authorId, String name, String avatarUrl, String body, LocalDateTime createdAt) {}
    record Draft(String body, Long jobId) {}

    static final String OPEN_JOB = "j.status='APPROVED' and not j.hidden and j.deleted_at is null and (j.application_deadline is null or j.application_deadline>=current_date)";
    private static final String NAME = "trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,'')))";
    private static final String POSTS = """
        select p.id,p.author_id,%s as name,u.avatar_url,coalesce(s.headline,'') as headline,p.body,p.created_at,p.shared_job,
               j.id as job_id,j.title as job_title,j.company,
               (select count(*) from social.likes l where l.post_id=p.id and %s) as likes,
               exists(select 1 from social.likes l where l.post_id=p.id and l.author_id=:viewer) as liked,
               (select count(*) from social.comments c where c.post_id=p.id and not c.hidden and %s) as comments
        from social.posts p join users u on u.id=p.author_id left join social.profiles s on s.user_id=p.author_id
        left join jobs j on j.id=p.job_id and %s
        where not p.hidden and %s
        """.formatted(NAME,visibleAuthor("l.author_id"),visibleAuthor("c.author_id"),OPEN_JOB,visibleAuthor("p.author_id"));
    private static final String COMMENTS = """
        select c.id,c.author_id,%s as name,u.avatar_url,c.body,c.created_at from social.comments c join users u on u.id=c.author_id
        where c.post_id=:post and not c.hidden and %s
        """.formatted(NAME,visibleAuthor("c.author_id"));

    List<Post> posts(long viewer, String scope, Long cursor) {
        return posts(viewer, scope, cursor, "", null);
    }
    List<Post> posts(long viewer, String scope, Long cursor, String search) {
        return posts(viewer, scope, cursor, search, null);
    }
    List<Post> posts(long viewer, String scope, Long cursor, String search, Long authorId) {
        String filter = switch (scope) {
            case "discover" -> "";
            case "connections" -> """
                and (p.author_id=:viewer or exists(select 1 from social.connections r where r.accepted
                and r.low_id=least(p.author_id,:viewer) and r.high_id=greatest(p.author_id,:viewer)))
                """;
            default -> throw new IllegalArgumentException("social.invalidFilter");
        };
        String term = Objects.toString(search, "").strip();
        Map<String, Object> args = new HashMap<>();
        args.put("viewer", viewer);
        args.put("cursor", before(cursor));
        String authorClause = "";
        if (authorId != null) {
            args.put("authorId", authorId);
            authorClause = " and p.author_id = :authorId ";
        }
        String searchClause = "";
        if (!term.isEmpty()) {
            String escaped = "%" + term.toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            args.put("search", escaped);
            searchClause = """
                 and (lower(p.body) like :search escape '!'
                  or lower(coalesce(j.title,'')) like :search escape '!'
                  or lower(coalesce(j.company,'')) like :search escape '!'
                  or lower(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,''))) like :search escape '!')
                """;
        }
        return db.rows(POSTS + filter + authorClause + searchClause + " and p.id<:cursor order by p.id desc limit 25",
                args, Post.class);
    }
    Post post(long viewer,long id) {
        return db.one(POSTS+" and p.id=:post",Map.of("viewer",viewer,"post",id),Post.class);
    }

    @Transactional
    Post create(long viewer,Draft draft) {
        db.lockUser(viewer);
        db.requireMember(viewer);
        long job=draft.jobId()==null ? 0 : draft.jobId();
        if (draft.jobId()!=null && !db.exists("select 1 from jobs j where j.id=:job and "+OPEN_JOB,Map.of("job",job))) throw missing();
        long id=db.insert("insert into social.posts(author_id,body,job_id,shared_job) values(:viewer,:body,nullif(:job,0),:shared)",
                Map.of("viewer",viewer,"body",text(draft.body(),4000),"job",job,"shared",draft.jobId()!=null));
        return post(viewer,id);
    }

    @Transactional
    Post edit(long viewer,long id,String body) {
        db.lockUser(viewer);
        db.requireMember(viewer);
        if (db.update("update social.posts set body=:body where id=:id and author_id=:viewer and not hidden",
                Map.of("id",id,"viewer",viewer,"body",text(body,4000)))==0) throw missing();
        return post(viewer,id);
    }
    @Transactional
    void delete(long viewer,long id) {
        db.lockUser(viewer);
        db.requireMember(viewer);
        if (db.update("delete from social.posts where id=:id and author_id=:viewer",Map.of("id",id,"viewer",viewer))==0) throw missing();
    }

    @Transactional
    void like(long viewer,long post,boolean on) {
        db.lockUser(viewer);
        db.requireMember(viewer);
        post(viewer,post);
        var args=Map.of("post",post,"viewer",viewer);
        if (!on) db.update("delete from social.likes where post_id=:post and author_id=:viewer",args);
        else if (!db.exists("select 1 from social.likes where post_id=:post and author_id=:viewer",args))
            db.update("insert into social.likes(post_id,author_id) values(:post,:viewer)",args);
    }

    List<Comment> comments(long viewer,long post,Long cursor) {
        post(viewer,post);
        return db.rows(COMMENTS+" and c.id<:cursor order by c.id desc limit 25",
                Map.of("viewer",viewer,"post",post,"cursor",before(cursor)),Comment.class);
    }

    @Transactional
    Comment comment(long viewer,long post,String body) {
        long author=db.one("select author_id from social.posts where id=:post",Map.of("post",post),Long.class);
        if (author==viewer) {
            db.lockUser(viewer);
            db.requireMember(viewer);
        } else db.lockPair(viewer,author);
        post(viewer,post);
        long id=db.insert("insert into social.comments(post_id,author_id,body) values(:post,:viewer,:body)",
                Map.of("post",post,"viewer",viewer,"body",text(body,1500)));
        directory.notice(viewer,author,"SOCIAL_COMMENT",post);
        return db.one(COMMENTS+" and c.id=:id",Map.of("post",post,"viewer",viewer,"id",id),Comment.class);
    }
}
