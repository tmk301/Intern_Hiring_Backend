package com.internhiring.backend.social;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.internhiring.backend.social.NetworkStore.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class NetworkFeed {
    private static final int MAX_ATTACHMENTS = 5;
    private static final int MAX_MENTIONS = 20;
    private static final Set<String> VISIBILITIES = Set.of("PUBLIC", "CONNECTIONS", "ONLY_ME");
    private static final Set<String> COMMENT_POLICIES = Set.of("EVERYONE", "CONNECTIONS", "DISABLED");

    private final NetworkStore db;
    private final NetworkDirectory directory;
    private final ObjectMapper objectMapper = new ObjectMapper();

    record Attachment(Long id, String kind, String url, String fileName, String contentType, long sizeBytes) {}
    private record AttachmentRow(long id, long postId, String kind, String url, String fileName, String contentType, long sizeBytes) {}

    private record PostRow(long id, long authorId, String name, String avatarUrl, String body,
                           LocalDateTime createdAt, LocalDateTime editedAt, int editCount,
                           boolean sharedJob, Long jobId, String jobTitle, String company,
                           String visibility, String commentPolicy, LocalDateTime scheduledAt, boolean canComment,
                           boolean hasSharedPost, Long sharedPostId,
                           long likes, boolean liked, boolean saved, long comments, long shares) {}

    record SharedPost(long id, long authorId, String name, String avatarUrl, String body,
                      LocalDateTime createdAt, boolean sharedJob, Long jobId, String jobTitle, String company,
                      String visibility, List<Attachment> attachments) {}

    record Post(long id, long authorId, String name, String avatarUrl, String body,
                LocalDateTime createdAt, LocalDateTime editedAt, int editCount,
                boolean sharedJob, Long jobId, String jobTitle, String company,
                String visibility, String commentPolicy, LocalDateTime scheduledAt, boolean canComment,
                boolean hasSharedPost, Long sharedPostId, SharedPost sharedPost,
                List<Attachment> attachments, long likes, boolean liked, boolean saved, long comments, long shares) {}

    private record PostRevisionRow(long id, int versionNo, String body, String visibility, String commentPolicy,
                                   boolean sharedJob, Long jobId, String jobTitle, String company,
                                   String attachmentsJson, LocalDateTime createdAt, LocalDateTime editedAt) {}

    record PostRevision(long id, int versionNo, boolean current, String body, String visibility, String commentPolicy,
                        boolean sharedJob, Long jobId, String jobTitle, String company,
                        List<Attachment> attachments, LocalDateTime timestamp) {}

    record ShareInput(String body, String visibility, String commentPolicy) {}

    record CommentMention(long userId, String name) {}
    private record CommentMentionRow(long commentId, long userId, String name) {}
    private record CommentParentRow(long id, long authorId, Long parentId) {}
    private record CommentRow(long id, long authorId, String name, String avatarUrl, String body,
                              LocalDateTime createdAt, Long parentId, long likes, boolean liked, long replyCount) {}
    record Comment(long id, long authorId, String name, String avatarUrl, String body, LocalDateTime createdAt,
                   Long parentId, long likes, boolean liked, long replyCount,
                   List<CommentMention> mentions, List<Comment> replies) {}
    record CommentInput(String body, Long parentId, List<Long> mentionIds) {}

    record PostInput(String body, Long jobId, String visibility, String commentPolicy,
                     String scheduledAt, List<Attachment> attachments, Boolean clearDraft, Boolean clearJob) {}

    private record DraftRow(String body, String visibility, String commentPolicy, Long jobId,
                            LocalDateTime scheduledAt, String attachmentsJson, LocalDateTime updatedAt) {}

    record SavedDraft(String body, String visibility, String commentPolicy, Long jobId,
                      LocalDateTime scheduledAt, List<Attachment> attachments, LocalDateTime updatedAt) {}

    static final String OPEN_JOB = "j.status='APPROVED' and not j.hidden and j.deleted_at is null and (j.application_deadline is null or j.application_deadline>=current_date)";
    private static final String NAME = "trim(concat(concat(coalesce(u.first_name,''),' '),coalesce(u.last_name,'')))";
    private static final String IS_CONNECTED = """
            exists(select 1 from social.connections r where r.accepted
            and r.low_id=least(p.author_id,:viewer) and r.high_id=greatest(p.author_id,:viewer))
            """;
    private static final String CAN_VIEW_POST =
            "(p.author_id=:viewer or ((p.scheduled_at is null or p.scheduled_at<=:now) and (p.visibility='PUBLIC' or (p.visibility='CONNECTIONS' and " + IS_CONNECTED + "))))";
    private static final String CAN_COMMENT_SQL =
            "case when p.comment_policy='DISABLED' then false when p.author_id=:viewer then true when p.comment_policy='EVERYONE' then true when p.comment_policy='CONNECTIONS' then " + IS_CONNECTED + " else false end";

    private static final String POSTS = """
        select p.id,p.author_id,%s as name,u.avatar_url,p.body,p.created_at,p.edited_at,p.edit_count,p.shared_job,
               j.id as job_id,j.title as job_title,j.company,
               p.visibility,p.comment_policy,p.scheduled_at,(%s) as can_comment,
               p.has_shared_post,p.shared_post_id,
               (select count(*) from social.likes l where l.post_id=p.id and %s) as likes,
               exists(select 1 from social.likes l where l.post_id=p.id and l.author_id=:viewer) as liked,
               exists(select 1 from social.saved_posts sv where sv.post_id=p.id and sv.user_id=:viewer) as saved,
               (select count(*) from social.comments c where c.post_id=p.id and not c.hidden and %s) as comments,
               (select count(*) from social.posts sp where sp.shared_post_id=p.id and not sp.hidden
                  and (sp.scheduled_at is null or sp.scheduled_at<=:now) and %s) as shares
        from social.posts p join users u on u.id=p.author_id
        left join jobs j on j.id=p.job_id and %s
        where not p.hidden and %s and %s
        """.formatted(NAME, CAN_COMMENT_SQL, visibleAuthor("l.author_id"), visibleAuthor("c.author_id"),
            visibleAuthor("sp.author_id"), OPEN_JOB, visibleAuthor("p.author_id"), CAN_VIEW_POST);

    private static final String COMMENTS = """
        select c.id,c.author_id,%s as name,u.avatar_url,c.body,c.created_at,c.parent_id,
               (select count(*) from social.comment_likes cl where cl.comment_id=c.id and %s) as likes,
               exists(select 1 from social.comment_likes cl where cl.comment_id=c.id and cl.author_id=:viewer) as liked,
               (select count(*) from social.comments rc where rc.parent_id=c.id and not rc.hidden and %s) as reply_count
        from social.comments c join users u on u.id=c.author_id
        where c.post_id=:post and not c.hidden and %s
        """.formatted(NAME, visibleAuthor("cl.author_id"), visibleAuthor("rc.author_id"), visibleAuthor("c.author_id"));

    List<Post> posts(long viewer, String scope, Long cursor) {
        return posts(viewer, scope, cursor, "", null);
    }

    List<Post> posts(long viewer, String scope, Long cursor, String search) {
        return posts(viewer, scope, cursor, search, null);
    }

    List<Post> posts(long viewer, String scope, Long cursor, String search, Long authorId) {
        Map<String, Object> args = new HashMap<>();
        args.put("viewer", viewer);
        args.put("cursor", before(cursor));
        args.put("now", LocalDateTime.now());

        if ("scheduled".equals(scope)) {
            List<PostRow> rows = db.rows(
                    POSTS + " and p.author_id=:viewer and p.scheduled_at is not null and p.scheduled_at>:now order by p.scheduled_at asc, p.id asc",
                    args, PostRow.class);
            return hydrate(viewer, rows);
        }

        String filter = switch (scope) {
            case "discover" -> " and (p.scheduled_at is null or p.scheduled_at<=:now) ";
            case "connections" -> " and (p.scheduled_at is null or p.scheduled_at<=:now) and (p.author_id=:viewer or " + IS_CONNECTED + ") ";
            case "mine" -> " and p.author_id=:viewer and (p.scheduled_at is null or p.scheduled_at<=:now) ";
            case "saved" -> " and (p.scheduled_at is null or p.scheduled_at<=:now) and exists(select 1 from social.saved_posts sv where sv.post_id=p.id and sv.user_id=:viewer) ";
            default -> throw new IllegalArgumentException("social.invalidFilter");
        };

        String authorClause = "";
        if (authorId != null) {
            args.put("authorId", authorId);
            authorClause = " and p.author_id = :authorId ";
        }

        String term = Objects.toString(search, "").strip();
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
        List<PostRow> rows = db.rows(
                POSTS + filter + authorClause + searchClause + " and p.id<:cursor order by p.id desc limit 25",
                args, PostRow.class);
        return hydrate(viewer, rows);
    }

    Post post(long viewer, long id) {
        PostRow row = db.one(POSTS + " and p.id=:post",
                Map.of("viewer", viewer, "post", id, "now", LocalDateTime.now()), PostRow.class);
        return hydrate(viewer, List.of(row)).getFirst();
    }

    @Transactional
    Post create(long viewer, PostInput input) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);

        String visibility = normalizeVisibility(input.visibility(), "PUBLIC");
        String commentPolicy = normalizeCommentPolicy(input.commentPolicy(), "EVERYONE");
        List<Attachment> attachments = validateAttachments(input.attachments());
        Long jobId = input.jobId();
        if (jobId != null) {
            requireRecruiterOwnedOpenJob(viewer, jobId);
        }

        String body = normalizeBody(input.body(), jobId != null || !attachments.isEmpty());
        LocalDateTime scheduledAt = parseScheduledAt(input.scheduledAt(), true);

        Map<String, Object> args = new HashMap<>();
        args.put("viewer", viewer);
        args.put("body", body);
        args.put("job", jobId == null ? 0L : jobId);
        args.put("shared", jobId != null);
        args.put("visibility", visibility);
        args.put("commentPolicy", commentPolicy);
        args.put("scheduledAt", new SqlParameterValue(Types.TIMESTAMP, scheduledAt));

        long id = db.insert("""
                insert into social.posts(author_id,body,job_id,shared_job,visibility,comment_policy,scheduled_at)
                values(:viewer,:body,nullif(:job,0),:shared,:visibility,:commentPolicy,:scheduledAt)
                """, args);
        savePostAttachments(id, attachments);

        if (Boolean.TRUE.equals(input.clearDraft())) {
            db.update("delete from social.post_drafts where author_id=:viewer", Map.of("viewer", viewer));
        }
        return post(viewer, id);
    }

    @Transactional
    Post edit(long viewer, long id, PostInput input) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);

        Post existing = post(viewer, id);
        if (existing.authorId() != viewer) {
            throw missing();
        }

        String visibility = normalizeVisibility(input.visibility(), existing.visibility());
        String commentPolicy = normalizeCommentPolicy(input.commentPolicy(), existing.commentPolicy());
        List<Attachment> attachments = input.attachments() != null
                ? validateAttachments(input.attachments())
                : existing.attachments();

        Long nextJobId;
        boolean nextSharedJob;
        if (Boolean.TRUE.equals(input.clearJob())) {
            nextJobId = null;
            nextSharedJob = false;
        } else if (input.jobId() != null) {
            if (!input.jobId().equals(existing.jobId())) {
                requireRecruiterOwnedOpenJob(viewer, input.jobId());
            }
            nextJobId = input.jobId();
            nextSharedJob = true;
        } else {
            nextJobId = existing.jobId();
            nextSharedJob = existing.sharedJob();
        }

        LocalDateTime nextScheduledAt = existing.scheduledAt();
        if (input.scheduledAt() != null) {
            if (input.scheduledAt().isBlank()) {
                nextScheduledAt = null;
            } else {
                nextScheduledAt = parseScheduledAt(input.scheduledAt(), true);
            }
        }

        String body = input.body() != null
                ? normalizeBody(input.body(), nextSharedJob || existing.hasSharedPost() || !attachments.isEmpty())
                : existing.body();

        boolean changed = !Objects.equals(body, existing.body())
                || !Objects.equals(visibility, existing.visibility())
                || !Objects.equals(commentPolicy, existing.commentPolicy())
                || nextSharedJob != existing.sharedJob()
                || !Objects.equals(nextJobId, existing.jobId())
                || !Objects.equals(nextScheduledAt, existing.scheduledAt())
                || !attachmentsEqual(attachments, existing.attachments());
        if (!changed) {
            return existing;
        }

        LocalDateTime now = LocalDateTime.now();
        boolean alreadyPublished = existing.scheduledAt() == null || !existing.scheduledAt().isAfter(now);
        if (alreadyPublished) {
            LocalDateTime previousEffectiveAt = existing.editedAt() != null
                    ? existing.editedAt()
                    : (existing.scheduledAt() != null ? existing.scheduledAt() : existing.createdAt());
            int nextVersionNo = existing.editCount() + 1;
            Map<String, Object> revArgs = new HashMap<>();
            revArgs.put("postId", id);
            revArgs.put("versionNo", nextVersionNo);
            revArgs.put("body", existing.body());
            revArgs.put("visibility", existing.visibility());
            revArgs.put("commentPolicy", existing.commentPolicy());
            revArgs.put("sharedJob", existing.sharedJob());
            revArgs.put("jobId", new SqlParameterValue(Types.BIGINT, existing.jobId()));
            revArgs.put("jobTitle", new SqlParameterValue(Types.VARCHAR, existing.jobTitle()));
            revArgs.put("company", new SqlParameterValue(Types.VARCHAR, existing.company()));
            revArgs.put("attachmentsJson", serializeDraftAttachments(existing.attachments()));
            revArgs.put("createdAt", new SqlParameterValue(Types.TIMESTAMP, previousEffectiveAt));
            revArgs.put("editedAt", new SqlParameterValue(Types.TIMESTAMP, now));
            db.update("""
                    insert into social.post_revisions(
                        post_id,version_no,body,visibility,comment_policy,
                        shared_job,job_id,job_title,company,attachments_json,created_at,edited_at
                    ) values(
                        :postId,:versionNo,:body,:visibility,:commentPolicy,
                        :sharedJob,:jobId,:jobTitle,:company,:attachmentsJson,:createdAt,:editedAt
                    )
                    """, revArgs);
        }

        Map<String, Object> args = new HashMap<>();
        args.put("id", id);
        args.put("viewer", viewer);
        args.put("body", body);
        args.put("visibility", visibility);
        args.put("commentPolicy", commentPolicy);
        args.put("job", nextJobId == null ? 0L : nextJobId);
        args.put("shared", nextSharedJob);
        args.put("scheduledAt", new SqlParameterValue(Types.TIMESTAMP, nextScheduledAt));
        args.put("editedAt", new SqlParameterValue(Types.TIMESTAMP, alreadyPublished ? now : existing.editedAt()));
        args.put("editCount", alreadyPublished ? existing.editCount() + 1 : existing.editCount());

        if (db.update("""
                update social.posts
                set body=:body, visibility=:visibility, comment_policy=:commentPolicy,
                    job_id=nullif(:job,0), shared_job=:shared, scheduled_at=:scheduledAt,
                    edited_at=:editedAt, edit_count=:editCount
                where id=:id and author_id=:viewer and not hidden
                """, args) == 0) {
            throw missing();
        }

        if (input.attachments() != null) {
            db.update("delete from social.post_attachments where post_id=:postId", Map.of("postId", id));
            savePostAttachments(id, attachments);
        }
        return post(viewer, id);
    }

    List<PostRevision> history(long viewer, long id) {
        Post current = post(viewer, id);
        List<PostRevisionRow> rows = db.rows("""
                select id, version_no, body, visibility, comment_policy,
                       shared_job, job_id, job_title, company, attachments_json, created_at, edited_at
                from social.post_revisions
                where post_id=:postId
                order by version_no desc, id desc
                """, Map.of("postId", id), PostRevisionRow.class);

        List<PostRevision> result = new ArrayList<>(rows.size() + 1);
        LocalDateTime currentTimestamp = current.editedAt() != null
                ? current.editedAt()
                : (current.scheduledAt() != null ? current.scheduledAt() : current.createdAt());
        result.add(new PostRevision(
                0L,
                rows.size() + 1,
                true,
                current.body(),
                current.visibility(),
                current.commentPolicy(),
                current.sharedJob(),
                current.jobId(),
                current.jobTitle(),
                current.company(),
                current.attachments(),
                currentTimestamp));
        for (PostRevisionRow r : rows) {
            result.add(new PostRevision(
                    r.id(),
                    r.versionNo(),
                    false,
                    r.body(),
                    r.visibility(),
                    r.commentPolicy(),
                    r.sharedJob(),
                    r.jobId(),
                    r.jobTitle(),
                    r.company(),
                    parseDraftAttachments(r.attachmentsJson()),
                    r.createdAt()));
        }
        return result;
    }

    @Transactional
    Post publishNow(long viewer, long id) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        if (db.update("""
                update social.posts
                set scheduled_at=null, created_at=current_timestamp
                where id=:id and author_id=:viewer and not hidden and scheduled_at is not null
                """, Map.of("id", id, "viewer", viewer)) == 0) {
            throw missing();
        }
        return post(viewer, id);
    }

    @Transactional
    Post share(long viewer, long originalPostId, ShareInput input) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);

        ShareTarget shareTarget = resolveShareTarget(viewer, originalPostId);
        long rootPostId = shareTarget.id();
        long rootAuthorId = shareTarget.authorId();

        String body = normalizeBody(input.body(), true);
        String visibility = normalizeVisibility(input.visibility(), "PUBLIC");
        String commentPolicy = normalizeCommentPolicy(input.commentPolicy(), "EVERYONE");

        Map<String, Object> args = new HashMap<>();
        args.put("viewer", viewer);
        args.put("body", body);
        args.put("visibility", visibility);
        args.put("commentPolicy", commentPolicy);
        args.put("sharedPostId", rootPostId);

        long id = db.insert("""
                insert into social.posts(
                    author_id,body,job_id,shared_job,visibility,comment_policy,scheduled_at,has_shared_post,shared_post_id
                ) values(
                    :viewer,:body,null,false,:visibility,:commentPolicy,null,true,:sharedPostId
                )
                """, args);
        if (rootAuthorId != viewer) {
            directory.notice(viewer, rootAuthorId, "SOCIAL_SHARE", id);
        }
        return post(viewer, id);
    }

    record ShareTarget(long id, long authorId) {}

    ShareTarget resolveShareTarget(long viewer, long originalPostId) {
        Post target = post(viewer, originalPostId);
        if (target.scheduledAt() != null && target.scheduledAt().isAfter(LocalDateTime.now())) {
            throw denied();
        }
        if (target.hasSharedPost()) {
            if (target.sharedPost() == null) {
                throw missing();
            }
            return new ShareTarget(target.sharedPost().id(), target.sharedPost().authorId());
        }
        return new ShareTarget(target.id(), target.authorId());
    }

    Map<Long, SharedPost> hydrateSharedPosts(long viewer, Collection<Long> sharedPostIds) {
        if (sharedPostIds == null || sharedPostIds.isEmpty()) return Map.of();
        List<Long> uniqueIds = sharedPostIds.stream().filter(Objects::nonNull).distinct().toList();
        if (uniqueIds.isEmpty()) return Map.of();

        List<PostRow> sharedRows = db.rows(
                POSTS + " and p.id in (:sharedIds) and (p.scheduled_at is null or p.scheduled_at<=:now)",
                Map.of("viewer", viewer, "sharedIds", uniqueIds, "now", LocalDateTime.now()),
                PostRow.class);
        if (sharedRows.isEmpty()) return Map.of();

        List<Long> foundIds = sharedRows.stream().map(PostRow::id).toList();
        List<AttachmentRow> attachmentRows = db.rows("""
                select id, post_id, kind, url, file_name, content_type, size_bytes
                from social.post_attachments
                where post_id in (:ids)
                order by sort_order asc, id asc
                """, Map.of("ids", foundIds), AttachmentRow.class);

        Map<Long, List<Attachment>> byPost = new HashMap<>();
        for (AttachmentRow a : attachmentRows) {
            byPost.computeIfAbsent(a.postId(), k -> new ArrayList<>())
                    .add(new Attachment(a.id(), a.kind(), a.url(), a.fileName(), a.contentType(), a.sizeBytes()));
        }

        Map<Long, SharedPost> result = new HashMap<>();
        for (PostRow sr : sharedRows) {
            result.put(sr.id(), new SharedPost(
                    sr.id(), sr.authorId(), sr.name(), sr.avatarUrl(), sr.body(), sr.createdAt(),
                    sr.sharedJob(), sr.jobId(), sr.jobTitle(), sr.company(), sr.visibility(),
                    byPost.getOrDefault(sr.id(), List.of())));
        }
        return result;
    }

    @Transactional
    void delete(long viewer, long id) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        if (db.update("delete from social.posts where id=:id and author_id=:viewer", Map.of("id", id, "viewer", viewer)) == 0)
            throw missing();
    }

    Optional<SavedDraft> getDraft(long viewer) {
        db.requireActiveUser(viewer);
        List<DraftRow> rows = db.rows("""
                select body, visibility, comment_policy, job_id, scheduled_at, attachments_json, updated_at
                from social.post_drafts where author_id=:viewer
                """, Map.of("viewer", viewer), DraftRow.class);
        if (rows.isEmpty()) return Optional.empty();
        DraftRow row = rows.getFirst();
        return Optional.of(new SavedDraft(
                row.body(),
                row.visibility(),
                row.commentPolicy(),
                row.jobId(),
                row.scheduledAt(),
                parseDraftAttachments(row.attachmentsJson()),
                row.updatedAt()));
    }

    @Transactional
    SavedDraft saveDraft(long viewer, PostInput input) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);

        String visibility = normalizeVisibility(input.visibility(), "PUBLIC");
        String commentPolicy = normalizeCommentPolicy(input.commentPolicy(), "EVERYONE");
        List<Attachment> attachments = validateAttachments(input.attachments());
        Long jobId = input.jobId();
        if (jobId != null) {
            requireRecruiterOwnedOpenJob(viewer, jobId);
        }

        String body = normalizeBody(input.body(), jobId != null || !attachments.isEmpty());
        LocalDateTime scheduledAt = parseScheduledAt(input.scheduledAt(), false);
        String attachmentsJson = serializeDraftAttachments(attachments);

        Map<String, Object> args = new HashMap<>();
        args.put("viewer", viewer);
        args.put("body", body);
        args.put("visibility", visibility);
        args.put("commentPolicy", commentPolicy);
        args.put("job", jobId == null ? 0L : jobId);
        args.put("scheduledAt", new SqlParameterValue(Types.TIMESTAMP, scheduledAt));
        args.put("attachmentsJson", attachmentsJson);

        int updated = db.update("""
                update social.post_drafts
                set body=:body, visibility=:visibility, comment_policy=:commentPolicy,
                    job_id=nullif(:job,0), scheduled_at=:scheduledAt,
                    attachments_json=:attachmentsJson, updated_at=current_timestamp
                where author_id=:viewer
                """, args);
        if (updated == 0) {
            db.update("""
                    insert into social.post_drafts(author_id,body,visibility,comment_policy,job_id,scheduled_at,attachments_json,updated_at)
                    values(:viewer,:body,:visibility,:commentPolicy,nullif(:job,0),:scheduledAt,:attachmentsJson,current_timestamp)
                    """, args);
        }
        return getDraft(viewer).orElseThrow();
    }

    @Transactional
    void deleteDraft(long viewer) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        db.update("delete from social.post_drafts where author_id=:viewer", Map.of("viewer", viewer));
    }

    @Transactional
    void like(long viewer, long postId, boolean on) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        Post p = post(viewer, postId);
        if (p.scheduledAt() != null && p.scheduledAt().isAfter(LocalDateTime.now())) {
            throw denied();
        }
        var args = Map.of("post", postId, "viewer", viewer);
        if (!on) db.update("delete from social.likes where post_id=:post and author_id=:viewer", args);
        else if (!db.exists("select 1 from social.likes where post_id=:post and author_id=:viewer", args))
            db.update("insert into social.likes(post_id,author_id) values(:post,:viewer)", args);
    }

    @Transactional
    void savePost(long viewer, long postId, boolean on) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        var args = Map.of("post", postId, "viewer", viewer);
        if (!on) {
            db.update("delete from social.saved_posts where post_id=:post and user_id=:viewer", args);
            return;
        }
        Post p = post(viewer, postId);
        if (p.scheduledAt() != null && p.scheduledAt().isAfter(LocalDateTime.now())) {
            throw denied();
        }
        if (!db.exists("select 1 from social.saved_posts where post_id=:post and user_id=:viewer", args)) {
            db.update("insert into social.saved_posts(post_id,user_id) values(:post,:viewer)", args);
        }
    }

    List<Comment> comments(long viewer, long postId, Long cursor) {
        post(viewer, postId);
        List<CommentRow> topLevel = db.rows(
                COMMENTS + " and c.parent_id is null and c.id<:cursor order by c.id desc limit 25",
                Map.of("viewer", viewer, "post", postId, "cursor", before(cursor)), CommentRow.class);
        return hydrateComments(viewer, postId, topLevel, true);
    }

    @Transactional
    Comment comment(long viewer, long postId, CommentInput input) {
        long author = db.one("select author_id from social.posts where id=:post", Map.of("post", postId), Long.class);
        if (author == viewer) {
            db.lockUser(viewer);
            db.requireActiveUser(viewer);
        } else db.lockPair(viewer, author);
        Post p = post(viewer, postId);
        if (p.scheduledAt() != null && p.scheduledAt().isAfter(LocalDateTime.now())) {
            throw denied();
        }
        if (!p.canComment()) {
            throw denied();
        }

        Long rootParentId = null;
        Long parentAuthorId = null;
        if (input.parentId() != null) {
            CommentParentRow parent = db.one("""
                    select c.id, c.author_id, c.parent_id
                    from social.comments c
                    where c.id=:parent and c.post_id=:post and not c.hidden and %s
                    """.formatted(visibleAuthor("c.author_id")),
                    Map.of("parent", input.parentId(), "post", postId, "viewer", viewer),
                    CommentParentRow.class);
            rootParentId = parent.parentId() != null ? parent.parentId() : parent.id();
            parentAuthorId = parent.authorId();
        }

        List<Long> mentionIds = validateMentions(viewer, input.mentionIds());

        Map<String, Object> args = new HashMap<>();
        args.put("post", postId);
        args.put("viewer", viewer);
        args.put("body", text(input.body(), 1500));
        args.put("parentId", new SqlParameterValue(Types.BIGINT, rootParentId));

        long id = db.insert("""
                insert into social.comments(post_id,author_id,body,parent_id)
                values(:post,:viewer,:body,:parentId)
                """, args);

        for (Long mentionedUserId : mentionIds) {
            db.update("insert into social.comment_mentions(comment_id,mentioned_user_id) values(:comment,:mentioned)",
                    Map.of("comment", id, "mentioned", mentionedUserId));
        }

        Set<Long> notified = new HashSet<>();
        notified.add(viewer);
        for (Long mentionedUserId : mentionIds) {
            if (notified.add(mentionedUserId)) {
                directory.notice(viewer, mentionedUserId, "SOCIAL_MENTION", postId);
            }
        }
        if (parentAuthorId != null && notified.add(parentAuthorId)) {
            directory.notice(viewer, parentAuthorId, "SOCIAL_COMMENT_REPLY", postId);
        }
        if (notified.add(author)) {
            directory.notice(viewer, author, "SOCIAL_COMMENT", postId);
        }

        CommentRow row = db.one(COMMENTS + " and c.id=:id",
                Map.of("post", postId, "viewer", viewer, "id", id), CommentRow.class);
        return hydrateComments(viewer, postId, List.of(row), false).getFirst();
    }

    @Transactional
    void likeComment(long viewer, long commentId, boolean on) {
        db.lockUser(viewer);
        db.requireActiveUser(viewer);
        long postId = db.one(
                "select c.post_id from social.comments c where c.id=:comment and not c.hidden and " + visibleAuthor("c.author_id"),
                Map.of("comment", commentId, "viewer", viewer), Long.class);
        Post p = post(viewer, postId);
        if (p.scheduledAt() != null && p.scheduledAt().isAfter(LocalDateTime.now())) {
            throw denied();
        }
        var args = Map.of("comment", commentId, "viewer", viewer);
        if (!on) {
            db.update("delete from social.comment_likes where comment_id=:comment and author_id=:viewer", args);
        } else if (!db.exists("select 1 from social.comment_likes where comment_id=:comment and author_id=:viewer", args)) {
            db.update("insert into social.comment_likes(comment_id,author_id) values(:comment,:viewer)", args);
        }
    }

    private List<Long> validateMentions(long viewer, List<Long> rawMentionIds) {
        if (rawMentionIds == null || rawMentionIds.isEmpty()) return List.of();
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : rawMentionIds) {
            if (id == null) continue;
            unique.add(id);
            if (unique.size() > MAX_MENTIONS) {
                throw new IllegalArgumentException("social.tooManyMentions");
            }
        }
        for (Long targetId : unique) {
            if (targetId == viewer || !db.connected(viewer, targetId)) {
                throw denied();
            }
        }
        return List.copyOf(unique);
    }

    private List<Comment> hydrateComments(long viewer, long postId, List<CommentRow> rows, boolean includeReplies) {
        if (rows.isEmpty()) return List.of();
        List<Long> topIds = rows.stream().map(CommentRow::id).toList();
        List<CommentRow> replyRows = includeReplies
                ? db.rows(COMMENTS + " and c.parent_id in (:parents) order by c.id asc",
                        Map.of("viewer", viewer, "post", postId, "parents", topIds), CommentRow.class)
                : List.of();

        List<Long> allIds = new ArrayList<>(topIds.size() + replyRows.size());
        allIds.addAll(topIds);
        for (CommentRow r : replyRows) allIds.add(r.id());

        List<CommentMentionRow> mentionRows = db.rows("""
                select m.comment_id, m.mentioned_user_id as user_id, %s as name
                from social.comment_mentions m join users u on u.id=m.mentioned_user_id
                where m.comment_id in (:ids) and %s
                order by m.mentioned_user_id asc
                """.formatted(NAME, visibleAuthor("m.mentioned_user_id")),
                Map.of("ids", allIds, "viewer", viewer), CommentMentionRow.class);

        Map<Long, List<CommentMention>> mentionsByComment = new HashMap<>();
        for (CommentMentionRow m : mentionRows) {
            mentionsByComment.computeIfAbsent(m.commentId(), k -> new ArrayList<>())
                    .add(new CommentMention(m.userId(), m.name()));
        }

        Map<Long, List<Comment>> repliesByParent = new HashMap<>();
        for (CommentRow r : replyRows) {
            if (r.parentId() == null) continue;
            repliesByParent.computeIfAbsent(r.parentId(), k -> new ArrayList<>())
                    .add(new Comment(
                            r.id(), r.authorId(), r.name(), r.avatarUrl(), r.body(), r.createdAt(),
                            r.parentId(), r.likes(), r.liked(), 0L,
                            mentionsByComment.getOrDefault(r.id(), List.of()),
                            List.of()));
        }

        return rows.stream().map(r -> new Comment(
                r.id(), r.authorId(), r.name(), r.avatarUrl(), r.body(), r.createdAt(),
                r.parentId(), r.likes(), r.liked(), r.replyCount(),
                mentionsByComment.getOrDefault(r.id(), List.of()),
                repliesByParent.getOrDefault(r.id(), List.of())
        )).toList();
    }

    private List<Post> hydrate(long viewer, List<PostRow> rows) {
        if (rows.isEmpty()) return List.of();
        List<Long> ids = rows.stream().map(PostRow::id).toList();
        List<Long> sharedIds = rows.stream()
                .map(PostRow::sharedPostId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        List<PostRow> sharedRows = sharedIds.isEmpty()
                ? List.of()
                : db.rows(POSTS + " and p.id in (:sharedIds) and (p.scheduled_at is null or p.scheduled_at<=:now)",
                        Map.of("viewer", viewer, "sharedIds", sharedIds, "now", LocalDateTime.now()), PostRow.class);

        List<Long> allAttachmentPostIds = new ArrayList<>(ids.size() + sharedRows.size());
        allAttachmentPostIds.addAll(ids);
        for (PostRow sr : sharedRows) allAttachmentPostIds.add(sr.id());

        List<AttachmentRow> attachmentRows = db.rows("""
                select id, post_id, kind, url, file_name, content_type, size_bytes
                from social.post_attachments
                where post_id in (:ids)
                order by sort_order asc, id asc
                """, Map.of("ids", allAttachmentPostIds), AttachmentRow.class);

        Map<Long, List<Attachment>> byPost = new HashMap<>();
        for (AttachmentRow a : attachmentRows) {
            byPost.computeIfAbsent(a.postId(), k -> new ArrayList<>())
                    .add(new Attachment(a.id(), a.kind(), a.url(), a.fileName(), a.contentType(), a.sizeBytes()));
        }

        Map<Long, SharedPost> sharedById = new HashMap<>();
        for (PostRow sr : sharedRows) {
            sharedById.put(sr.id(), new SharedPost(
                    sr.id(), sr.authorId(), sr.name(), sr.avatarUrl(), sr.body(), sr.createdAt(),
                    sr.sharedJob(), sr.jobId(), sr.jobTitle(), sr.company(), sr.visibility(),
                    byPost.getOrDefault(sr.id(), List.of())));
        }

        return rows.stream().map(r -> new Post(
                r.id(), r.authorId(), r.name(), r.avatarUrl(), r.body(), r.createdAt(), r.editedAt(), r.editCount(),
                r.sharedJob(), r.jobId(), r.jobTitle(), r.company(),
                r.visibility(), r.commentPolicy(), r.scheduledAt(), r.canComment(),
                r.hasSharedPost(), r.sharedPostId(),
                r.sharedPostId() != null ? sharedById.get(r.sharedPostId()) : null,
                byPost.getOrDefault(r.id(), List.of()),
                r.likes(), r.liked(), r.saved(), r.comments(), r.shares()
        )).toList();
    }

    private void savePostAttachments(long postId, List<Attachment> attachments) {
        for (int i = 0; i < attachments.size(); i++) {
            Attachment a = attachments.get(i);
            db.update("""
                    insert into social.post_attachments(post_id,kind,url,file_name,content_type,size_bytes,sort_order)
                    values(:postId,:kind,:url,:fileName,:contentType,:sizeBytes,:sortOrder)
                    """, Map.of(
                    "postId", postId,
                    "kind", a.kind(),
                    "url", a.url(),
                    "fileName", a.fileName(),
                    "contentType", a.contentType(),
                    "sizeBytes", a.sizeBytes(),
                    "sortOrder", i));
        }
    }

    private void requireRecruiterOwnedOpenJob(long viewer, long jobId) {
        if (!db.exists("select 1 from users u where u.id=:viewer and u.role='RECRUITER'", Map.of("viewer", viewer))) {
            throw denied();
        }
        if (!db.exists("select 1 from jobs j where j.id=:job and j.recruiter_id=:viewer and " + OPEN_JOB,
                Map.of("job", jobId, "viewer", viewer))) {
            throw missing();
        }
    }

    private static String normalizeVisibility(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!VISIBILITIES.contains(value)) throw new IllegalArgumentException("social.invalidVisibility");
        return value;
    }

    private static String normalizeCommentPolicy(String raw, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!COMMENT_POLICIES.contains(value)) throw new IllegalArgumentException("social.invalidCommentPolicy");
        return value;
    }

    private static String normalizeBody(String raw, boolean allowBlank) {
        String stripped = raw == null ? "" : raw.strip();
        if (stripped.length() > 4000) throw new IllegalArgumentException("social.invalidText");
        if (stripped.isEmpty() && !allowBlank) throw new IllegalArgumentException("social.invalidText");
        return stripped;
    }

    private static LocalDateTime parseScheduledAt(String raw, boolean mustBeFuture) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        LocalDateTime parsed;
        try {
            if (trimmed.endsWith("Z") || trimmed.matches(".*[+-]\\d{2}:?\\d{2}$")) {
                parsed = OffsetDateTime.parse(trimmed).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            } else {
                parsed = LocalDateTime.parse(trimmed);
            }
        } catch (Exception ex) {
            try {
                parsed = Instant.parse(trimmed).atZone(ZoneId.systemDefault()).toLocalDateTime();
            } catch (Exception ex2) {
                throw new IllegalArgumentException("social.invalidSchedule");
            }
        }
        if (mustBeFuture && !parsed.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("social.invalidSchedule");
        }
        return parsed;
    }

    private static List<Attachment> validateAttachments(List<Attachment> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        if (raw.size() > MAX_ATTACHMENTS) {
            throw new IllegalArgumentException("social.tooManyAttachments");
        }
        List<Attachment> result = new ArrayList<>(raw.size());
        for (Attachment a : raw) {
            if (a == null) throw new IllegalArgumentException("social.invalidAttachment");
            String kind = SocialMediaService.normalizeKind(a.kind());
            SocialMediaService.validateSize(kind, a.sizeBytes());
            String url = a.url() == null ? "" : a.url().trim();
            if (url.isEmpty() || url.length() > 2000 || !SocialMediaService.isSafeAttachmentUrl(url)) {
                throw new IllegalArgumentException("social.invalidAttachment");
            }
            String fileName = a.fileName() == null ? "" : a.fileName().trim();
            if (fileName.isEmpty() || fileName.length() > 255) {
                throw new IllegalArgumentException("social.invalidAttachment");
            }
            String contentType = (a.contentType() == null || a.contentType().isBlank())
                    ? "application/octet-stream"
                    : a.contentType().trim();
            if (contentType.length() > 150) contentType = contentType.substring(0, 150);
            result.add(new Attachment(null, kind, url, fileName, contentType, a.sizeBytes()));
        }
        return result;
    }

    private static boolean attachmentsEqual(List<Attachment> a, List<Attachment> b) {
        List<Attachment> left = a == null ? List.of() : a;
        List<Attachment> right = b == null ? List.of() : b;
        if (left.size() != right.size()) return false;
        for (int i = 0; i < left.size(); i++) {
            Attachment x = left.get(i);
            Attachment y = right.get(i);
            if (!Objects.equals(x.kind(), y.kind())
                    || !Objects.equals(x.url(), y.url())
                    || !Objects.equals(x.fileName(), y.fileName())
                    || !Objects.equals(x.contentType(), y.contentType())
                    || x.sizeBytes() != y.sizeBytes()) {
                return false;
            }
        }
        return true;
    }

    private String serializeDraftAttachments(List<Attachment> attachments) {
        try {
            return objectMapper.writeValueAsString(attachments);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize draft attachments", ex);
        }
    }

    private List<Attachment> parseDraftAttachments(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }
}
