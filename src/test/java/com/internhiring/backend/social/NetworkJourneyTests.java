package com.internhiring.backend.social;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.entity.Job;
import com.internhiring.backend.entity.JobStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.repository.AuditLogRepository;
import com.internhiring.backend.repository.JobRepository;
import com.internhiring.backend.repository.NotificationRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.security.SupabaseTokenVerificationService;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import javax.sql.DataSource;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"admin.password=", "security.rate-limit.enabled=false", "social.enabled=true",
                      "social.media.local-dir=${java.io.tmpdir}/internhiring-social-test-media",
                      "spring.datasource.url=jdbc:h2:mem:socialtest;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NetworkJourneyTests {
    @org.springframework.test.context.DynamicPropertySource
    static void databaseForJourney(org.springframework.test.context.DynamicPropertyRegistry props) {
        // This suite creates and drops its schema. PostgreSQL verification uses a dedicated loopback database.
        String port = System.getenv("NETWORK_TEST_PG_PORT");
        if (port != null) {
            int pgPort = Integer.parseInt(port);
            props.add("spring.datasource.url", () -> "jdbc:postgresql://127.0.0.1:" + pgPort + "/network_journey_test");
            props.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
            props.add("spring.datasource.username", () -> "networktest");
            props.add("spring.datasource.password", () -> System.getenv("NETWORK_TEST_PG_PASSWORD"));
            props.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        }
    }
    @Autowired DataSource database;
    @Autowired UserRepository users;
    @Autowired JobRepository jobs;
    @Autowired NotificationRepository notifications;
    @Autowired AuditLogRepository auditLogs;
    @Autowired UserPresenceService presenceService;
    @MockitoBean SupabaseTokenVerificationService tokens;
    @LocalServerPort int port;
    private final ObjectMapper mapper = new ObjectMapper();
    private RestClient http;
    private JdbcTemplate jdbc;
    private long a, b, c;
    private long migratedUser;

    @BeforeAll void schema() throws SQLException {
        jdbc = new JdbcTemplate(database);
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V31__professional_network.sql"),
                new ClassPathResource("db/migration/V32__social_moderation_audit_constraints.sql")
        ).execute(database);
        alignH2ForeignKeyNames();
        migratedUser = member("Legacy");
        jdbc.update("insert into social.profiles(user_id,headline,bio) values (?, 'Old title', 'Old text')", migratedUser);
        jdbc.update("insert into social.posts(author_id,body,shared_job) values (?, 'Existing post', false)", migratedUser);
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V36__link_social_activity_to_users.sql"),
                new ClassPathResource("db/migration/V37__social_feed_composer_features.sql"),
                new ClassPathResource("db/migration/V38__message_attachments.sql"),
                new ClassPathResource("db/migration/V39__comment_likes_replies_mentions.sql"),
                new ClassPathResource("db/migration/V40__post_shares.sql"),
                new ClassPathResource("db/migration/V41__saved_posts.sql"),
                new ClassPathResource("db/migration/V42__message_shared_posts.sql"),
                new ClassPathResource("db/migration/V43__messaging_enhancements.sql"),
                new ClassPathResource("db/migration/V44__post_edit_history.sql")
        ).execute(database);
    }

    // V31 let the database name its foreign keys. V36 uses PostgreSQL's generated names.
    private void alignH2ForeignKeyNames() throws SQLException {
        try (var connection = database.getConnection()) {
            var metadata = connection.getMetaData();
            if (!metadata.getDatabaseProductName().equals("H2")) return;
            try (var keys = metadata.getExportedKeys(null, "SOCIAL", "PROFILES")) {
                while (keys.next()) {
                    String table = keys.getString("FKTABLE_NAME");
                    String name = table + "_" + keys.getString("FKCOLUMN_NAME") + "_fkey";
                    jdbc.execute("alter table social." + table + " rename constraint " + keys.getString("FK_NAME") + " to " + name);
                }
            }
        }
    }
    @AfterAll void clearNetworkSchema() {
        // Hibernate owns the disposable baseline tables, Flyway's network schema is externally initialized here.
        jdbc.execute("drop schema if exists social cascade");
    }
    @BeforeEach void setup() {
        http = RestClient.create("http://localhost:" + port);
        a = member("Alice"); b = member("Bao"); c = member("Chi");
    }
    long member(String name) {
        return member(name, Role.CANDIDATE);
    }
    long member(String name, Role role) {
        var user = new User();
        user.setSupabaseId(UUID.randomUUID());
        user.setEmail(user.getSupabaseId()+"@example.test");
        user.setFirstName(name);
        user.setRole(role);
        user = users.save(user);
        mockToken(user);
        return user.getId();
    }
    void mockToken(User user) {
        when(tokens.verifyToken("user-"+user.getId())).thenReturn(Jwts.claims().subject(user.getSupabaseId().toString()).build());
    }
    String jwtFor(long userId, long expEpochSeconds) {
        User user = users.findById(userId).orElseThrow();
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("{\"sub\":\"" + user.getSupabaseId() + "\",\"exp\":" + expEpochSeconds + "}").getBytes(StandardCharsets.UTF_8));
        String jwt = header + "." + payload + ".sig";
        when(tokens.verifyToken(jwt)).thenReturn(Jwts.claims().subject(user.getSupabaseId().toString()).build());
        return jwt;
    }
    JsonNode call(long who, String method, String path, Object body, int status) {
        var request = http.method(org.springframework.http.HttpMethod.valueOf(method)).uri("/api/"+path)
                .header("Authorization","Bearer user-"+who).contentType(org.springframework.http.MediaType.APPLICATION_JSON);
        if (body != null) request.body(body);
        return request.exchange((req,res)-> {
            String payload = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(res.getStatusCode().value()).as("%s %s %s",method,path,payload).isEqualTo(status);
            return payload.isBlank() ? mapper.nullNode() : mapper.readTree(payload);
        });
    }
    void connect() {
        call(a,"PUT","social/connections/"+b+"/invite",null,204);
        call(b,"PUT","social/connections/"+a+"/accept",null,204);
    }

    private StompSession connectStomp(WebSocketStompClient client, String bearerToken, CompletableFuture<Throwable> transportError) throws Exception {
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin("http://localhost:5173");
        StompHeaders connectHeaders = new StompHeaders();
        if (bearerToken != null) {
            connectHeaders.add("Authorization", "Bearer " + bearerToken);
        }
        StompSessionHandlerAdapter handler = new StompSessionHandlerAdapter() {
            @Override public void handleException(StompSession s, StompCommand c, StompHeaders h, byte[] p, Throwable ex) {
                transportError.complete(ex);
            }
            @Override public void handleTransportError(StompSession s, Throwable ex) {
                transportError.complete(ex);
            }
        };
        return client.connectAsync("ws://localhost:" + port + "/ws/inbox", wsHeaders, connectHeaders, handler)
                .get(5, TimeUnit.SECONDS);
    }

    @Test void peoplePagesCountSearchAndRespectBlocks() {
        String prefix = "Paging" + UUID.randomUUID().toString().replace("-", "");
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 26; i++) ids.add(member(prefix + i));
        call(a, "PUT", "social/blocks/" + ids.get(0), null, 204);
        var first = call(a, "GET", "social/profiles/page?search=" + prefix + "&page=1&size=10", null, 200);
        assertThat(first.path("totalElements").asLong()).isEqualTo(25);
        assertThat(first.path("totalPages").asInt()).isEqualTo(3);
        assertThat(first.path("items")).hasSize(10);
        var last = call(a, "GET", "social/profiles/page?search=" + prefix + "&page=99&size=10", null, 200);
        assertThat(last.path("page").asInt()).isEqualTo(3);
        assertThat(last.path("items")).hasSize(5);
        assertThat(call(a, "GET", "social/profiles/page?size=21", null, 400)).isNotNull();
    }

    @Test void migratedAccountKeepsItsPostsAndCanPublishWithoutExposingArchivedFields() {
        mockToken(users.findById(migratedUser).orElseThrow());
        assertThat(jdbc.queryForObject("select bio from social.legacy_profile_fields where user_id=?", String.class, migratedUser))
                .isEqualTo("Old text");
        var account = call(a,"GET","social/profiles/"+migratedUser,null,200);
        assertThat(account.fieldNames()).toIterable().doesNotContain("joined", "headline", "bio");
        var oldPost = call(a,"GET","social/posts?authorId="+migratedUser,null,200).get(0);
        assertThat(oldPost.get("body").asText()).isEqualTo("Existing post");
        assertThat(oldPost.has("headline")).isFalse();
        call(migratedUser,"POST","social/posts",Map.of("body","New post"),200);

        // The repository soft-deletes users. Exercise the FK cascade with a physical delete.
        jdbc.update("delete from users where id=?", migratedUser);
        assertThat(jdbc.queryForObject("select count(*) from social.posts where author_id=?", Long.class, migratedUser)).isZero();
    }

    @Test void registeredAccountsCanUseTheNetworkImmediately() {
        var profile=call(a,"GET","social/profiles/"+b,null,200);
        assertThat(profile.path("name").asText()).isEqualTo("Bao");
        assertThat(profile.fieldNames()).toIterable()
                .doesNotContain("email", "cvList", "phoneNumber", "dob", "joined", "headline", "bio");
        assertThat(call(a,"GET","social/profiles?search=Bao",null,200))
                .anySatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(b));
        var post=call(b,"POST","social/posts",Map.of("body","Internship opportunity"),200);
        assertThat(post.has("headline")).isFalse();
        assertThat(call(c,"GET","social/posts",null,200).get(0).get("id")).isEqualTo(post.get("id"));
        assertThat(call(a,"GET","social/posts?scope=connections",null,200)).isEmpty();
        call(a,"POST","messaging/conversations/"+b,null,403);
        connect();
        assertThat(jdbc.queryForObject("select count(*) from social.legacy_profile_fields where user_id in (?,?)", Long.class, a, b)).isZero();
        assertThat(call(a,"GET","social/posts?scope=connections",null,200).get(0).get("id")).isEqualTo(post.get("id"));
        var thread=call(a,"POST","messaging/conversations/"+b,null,200).get("id").asLong();
        var path="messaging/conversations/"+thread+"/messages";
        var send=Map.of("body","Hello","clientMessageId",UUID.randomUUID().toString());
        var message=call(a,"POST",path,send,200);
        assertThat(call(a,"POST",path,send,200).get("id")).isEqualTo(message.get("id"));
        assertThat(call(b,"GET",path,null,200)).hasSize(1);
        call(c,"GET",path,null,404);
        call(b,"PUT","messaging/conversations/"+thread+"/read",Map.of("messageId",message.get("id").asLong()),204);
        assertThat(call(b,"GET","messaging/conversations",null,200).get(0).get("unread").asInt()).isZero();
        call(b,"PUT","social/blocks/"+a,null,204);
        call(a,"POST",path,send,403);
        assertThat(call(a,"GET",path,null,200)).hasSize(1);
        assertThat(call(a,"GET","social/posts?scope=connections",null,200)).isEmpty();
    }

    @Test void blockHidesCommentsAndLikesEvenOnThirdPartyPosts() {
        long id=call(c,"POST","social/posts",Map.of("body","Hello everyone"),200).get("id").asLong();
        call(b,"POST","social/posts/"+id+"/comments",Map.of("body","Comment"),200);
        call(b,"PUT","social/posts/"+id+"/like",null,204);
        call(a,"PUT","social/blocks/"+b,null,204);
        assertThat(call(a,"GET","social/posts/"+id+"/comments",null,200)).isEmpty();
        assertThat(call(a,"GET","social/posts/"+id,null,200).get("likes").asInt()).isZero();
    }

    @Test void mutualInviteAcceptsSingleConnection() {
        call(a,"PUT","social/connections/"+b+"/invite",null,204);
        call(b,"PUT","social/connections/"+a+"/invite",null,204);
        assertThat(call(a,"GET","social/profiles/"+b,null,200).get("relation").asText()).isEqualTo("CONNECTED");
        assertThat(call(b,"GET","social/profiles/"+a,null,200).get("relation").asText()).isEqualTo("CONNECTED");
    }

    @Test void moderationReviewsHideDuplicateReportsAndRecordAuditLogs() {
        long mod = member("Mod", Role.MODERATOR);
        long postId = call(b,"POST","social/posts",Map.of("body","Spam content"),200).get("id").asLong();
        long keepPostId = call(b,"POST","social/posts",Map.of("body","Valid content"),200).get("id").asLong();

        call(a,"POST","social/reports",Map.of("kind","POST","targetId",postId,"reason","Spam 1"),204);
        call(c,"POST","social/reports",Map.of("kind","POST","targetId",postId,"reason","Spam 2"),204);
        call(a,"POST","social/reports",Map.of("kind","POST","targetId",keepPostId,"reason","False alarm"),204);

        call(a,"GET","social/reports",null,403);
        call(a,"GET","social/reports/stats",null,403);
        var initialStats = call(mod,"GET","social/reports/stats",null,200);
        assertThat(initialStats.get("pending").asLong()).isEqualTo(3);
        assertThat(initialStats.get("hidden").asLong()).isZero();
        assertThat(initialStats.get("dismissed").asLong()).isZero();
        var pending = call(mod,"GET","social/reports?reviewed=false",null,200);
        assertThat(pending).hasSize(3);

        long spamReportId = -1;
        long keepReportId = -1;
        for (JsonNode r : pending) {
            if (r.get("targetId").asLong() == postId && spamReportId < 0) spamReportId = r.get("id").asLong();
            if (r.get("targetId").asLong() == keepPostId) keepReportId = r.get("id").asLong();
        }
        assertThat(spamReportId).isPositive();
        assertThat(keepReportId).isPositive();

        call(mod,"PUT","social/reports/"+spamReportId+"/hide",null,204);
        // Both duplicate reports for the hidden post should now be resolved, leaving only keepReportId pending.
        var remaining = call(mod,"GET","social/reports?reviewed=false",null,200);
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).get("id").asLong()).isEqualTo(keepReportId);
        var afterHide = call(mod,"GET","social/reports/stats",null,200);
        assertThat(afterHide.get("pending").asLong()).isEqualTo(1);
        assertThat(afterHide.get("hidden").asLong()).isEqualTo(2);
        call(a,"GET","social/posts/"+postId,null,404);

        call(mod,"PUT","social/reports/"+keepReportId+"/dismiss",null,204);
        var finalStats = call(mod,"GET","social/reports/stats",null,200);
        assertThat(finalStats.get("pending").asLong()).isZero();
        assertThat(finalStats.get("hidden").asLong()).isEqualTo(2);
        assertThat(finalStats.get("dismissed").asLong()).isEqualTo(1);
        assertThat(call(mod,"GET","social/reports?reviewed=false",null,200)).isEmpty();
        assertThat(call(a,"GET","social/posts/"+keepPostId,null,200).get("body").asText()).isEqualTo("Valid content");

        long finalSpamReportId = spamReportId;
        long finalKeepReportId = keepReportId;
        var logs = auditLogs.findAll();
        assertThat(logs).anySatisfy(l -> {
            assertThat(l.getAction().name()).isEqualTo("SOCIAL_REPORT_HIDDEN");
            assertThat(l.getTargetType().name()).isEqualTo("SOCIAL_REPORT");
            assertThat(l.getTargetId()).isEqualTo(finalSpamReportId);
            assertThat(l.getActorId()).isEqualTo(mod);
        });
        assertThat(logs).anySatisfy(l -> {
            assertThat(l.getAction().name()).isEqualTo("SOCIAL_REPORT_DISMISSED");
            assertThat(l.getTargetType().name()).isEqualTo("SOCIAL_REPORT");
            assertThat(l.getTargetId()).isEqualTo(finalKeepReportId);
            assertThat(l.getActorId()).isEqualTo(mod);
        });
    }

    @Test void cursorPaginationLoadsMoreThan100PostsInOrder() {
        call(b, "POST", "social/posts", Map.of("body", "Post #1"), 200);
        for (int i = 2; i <= 105; i++) {
            jdbc.update("insert into social.posts(author_id,body,shared_job) values(?,?,false)", b, "Post #" + i);
        }

        List<Long> seenIds = new ArrayList<>();
        List<String> seenBodies = new ArrayList<>();
        List<Integer> pageSizes = new ArrayList<>();
        Long cursor = null;

        while (true) {
            String path = "social/posts?scope=connections" + (cursor == null ? "" : "&before=" + cursor);
            JsonNode page = call(b, "GET", path, null, 200);
            if (page.isEmpty()) break;
            pageSizes.add(page.size());
            for (JsonNode item : page) {
                seenIds.add(item.get("id").asLong());
                seenBodies.add(item.get("body").asText());
            }
            if (page.size() < 25) break;
            cursor = page.get(page.size() - 1).get("id").asLong();
        }

        assertThat(pageSizes).containsExactly(25, 25, 25, 25, 5);
        assertThat(seenIds).hasSize(105).doesNotHaveDuplicates();
        for (int i = 1; i < seenIds.size(); i++) {
            assertThat(seenIds.get(i)).isLessThan(seenIds.get(i - 1));
        }
        assertThat(seenBodies.getFirst()).isEqualTo("Post #105");
        assertThat(seenBodies.getLast()).isEqualTo("Post #1");
    }

    @Test void sharedJobFallbackWhenHiddenExpiredOrDeletedAndPostEditDelete() {
        long recruiterId = member("HiringRecruiter", Role.RECRUITER);
        long otherRecruiterId = member("OtherRecruiter", Role.RECRUITER);
        User recruiter = users.findById(recruiterId).orElseThrow();

        Job openJob = new Job();
        openJob.setTitle("Backend Intern");
        openJob.setCompany("F Foundation");
        openJob.setRecruiter(recruiter);
        openJob.setStatus(JobStatus.APPROVED);
        openJob.setHidden(false);
        openJob.setApplicationDeadline(LocalDate.now().plusDays(14));
        openJob = jobs.save(openJob);

        Job pendingJob = new Job();
        pendingJob.setTitle("Pending Role");
        pendingJob.setRecruiter(recruiter);
        pendingJob.setStatus(JobStatus.PENDING);
        pendingJob = jobs.save(pendingJob);

        Job expiredJob = new Job();
        expiredJob.setTitle("Expired Role");
        expiredJob.setRecruiter(recruiter);
        expiredJob.setStatus(JobStatus.APPROVED);
        expiredJob.setApplicationDeadline(LocalDate.now().minusDays(1));
        expiredJob = jobs.save(expiredJob);

        // Candidates cannot attach jobs; recruiters cannot attach another recruiter's job or non-open jobs.
        call(a, "POST", "social/posts", Map.of("body", "Candidate cannot attach job", "jobId", openJob.getId()), 403);
        call(otherRecruiterId, "POST", "social/posts", Map.of("body", "Other recruiter job", "jobId", openJob.getId()), 404);
        call(recruiterId, "POST", "social/posts", Map.of("body", "Cannot share pending", "jobId", pendingJob.getId()), 404);
        call(recruiterId, "POST", "social/posts", Map.of("body", "Cannot share expired", "jobId", expiredJob.getId()), 404);

        JsonNode created = call(recruiterId, "POST", "social/posts", Map.of("body", "Hiring now!", "jobId", openJob.getId()), 200);
        long postId = created.get("id").asLong();
        assertThat(created.get("sharedJob").asBoolean()).isTrue();
        assertThat(created.get("jobId").asLong()).isEqualTo(openJob.getId());
        assertThat(created.get("jobTitle").asText()).isEqualTo("Backend Intern");

        JsonNode edited = call(recruiterId, "PUT", "social/posts/" + postId, Map.of("body", "Updated hiring note"), 200);
        assertThat(edited.get("body").asText()).isEqualTo("Updated hiring note");
        assertThat(edited.get("jobId").asLong()).isEqualTo(openJob.getId());
        call(b, "PUT", "social/posts/" + postId, Map.of("body", "Hijack"), 404);

        // Hidden job keeps post intact but clears jobId so UI displays unavailable notice.
        openJob.setHidden(true);
        jobs.save(openJob);
        JsonNode afterHide = call(b, "GET", "social/posts/" + postId, null, 200);
        assertThat(afterHide.get("sharedJob").asBoolean()).isTrue();
        assertThat(afterHide.get("jobId").isNull()).isTrue();

        // Expired job also falls back cleanly.
        openJob.setHidden(false);
        openJob.setApplicationDeadline(LocalDate.now().minusDays(2));
        jobs.save(openJob);
        JsonNode afterExpire = call(b, "GET", "social/posts/" + postId, null, 200);
        assertThat(afterExpire.get("sharedJob").asBoolean()).isTrue();
        assertThat(afterExpire.get("jobId").isNull()).isTrue();

        // Soft-deleted job also falls back cleanly.
        openJob.setApplicationDeadline(LocalDate.now().plusDays(5));
        openJob.setDeletedAt(LocalDateTime.now());
        jobs.save(openJob);
        JsonNode afterSoftDelete = call(b, "GET", "social/posts/" + postId, null, 200);
        assertThat(afterSoftDelete.get("sharedJob").asBoolean()).isTrue();
        assertThat(afterSoftDelete.get("jobId").isNull()).isTrue();

        call(b, "DELETE", "social/posts/" + postId, null, 404);
        call(recruiterId, "DELETE", "social/posts/" + postId, null, 204);
        call(b, "GET", "social/posts/" + postId, null, 404);
    }

    @Test void notificationsCreatedAndClearedOnBlock() {
        call(a, "PUT", "social/connections/" + b + "/invite", null, 204);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(b))
                .anySatisfy(n -> {
                    assertThat(n.getType()).isEqualTo("SOCIAL_INVITE");
                    assertThat(n.getMessage()).isEqualTo(Long.toString(a));
                });

        call(b, "PUT", "social/connections/" + a + "/accept", null, 204);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(a))
                .anySatisfy(n -> {
                    assertThat(n.getType()).isEqualTo("SOCIAL_ACCEPT");
                    assertThat(n.getMessage()).isEqualTo(Long.toString(b));
                });

        long postId = call(b, "POST", "social/posts", Map.of("body", "Ask me anything"), 200).get("id").asLong();
        call(a, "POST", "social/posts/" + postId + "/comments", Map.of("body", "Great post!"), 200);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(b))
                .anySatisfy(n -> {
                    assertThat(n.getType()).isEqualTo("SOCIAL_COMMENT");
                    assertThat(n.getMessage()).isEqualTo(Long.toString(postId));
                });

        call(a, "PUT", "social/blocks/" + b, null, 204);
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(a)).isEmpty();
        assertThat(notifications.findByUserIdOrderByCreatedAtDesc(b)).isEmpty();
    }

    @Test void historyAfterCursorCatchesUpMissedMessagesAndRestrictedUserCannotSend() {
        connect();
        long thread = call(a, "POST", "messaging/conversations/" + b, null, 200).get("id").asLong();
        String msgPath = "messaging/conversations/" + thread + "/messages";

        long m1 = call(a, "POST", msgPath, Map.of("body", "Msg 1", "clientMessageId", UUID.randomUUID().toString()), 200).get("id").asLong();
        long m2 = call(a, "POST", msgPath, Map.of("body", "Msg 2", "clientMessageId", UUID.randomUUID().toString()), 200).get("id").asLong();
        long m3 = call(a, "POST", msgPath, Map.of("body", "Msg 3", "clientMessageId", UUID.randomUUID().toString()), 200).get("id").asLong();
        long m4 = call(a, "POST", msgPath, Map.of("body", "Msg 4", "clientMessageId", UUID.randomUUID().toString()), 200).get("id").asLong();

        JsonNode catchUp = call(b, "GET", msgPath + "?after=" + m1, null, 200);
        assertThat(catchUp).hasSize(3);
        assertThat(catchUp.get(0).get("id").asLong()).isEqualTo(m2);
        assertThat(catchUp.get(1).get("id").asLong()).isEqualTo(m3);
        assertThat(catchUp.get(2).get("id").asLong()).isEqualTo(m4);

        call(b, "GET", msgPath + "?before=" + m4 + "&after=" + m1, null, 400);

        // Restricting A must immediately block sending new messages even on an existing conversation.
        User userA = users.findById(a).orElseThrow();
        userA.setRestricted(true);
        users.save(userA);
        call(a, "POST", msgPath, Map.of("body", "Blocked send", "clientMessageId", UUID.randomUUID().toString()), 403);
    }

    @Test void stompWebSocketEnforcesAuthAndDeliversRealTimeInboxEvents() throws Exception {
        connect();
        long mod = member("WsMod", Role.MODERATOR);
        long thread = call(a, "POST", "messaging/conversations/" + b, null, 200).get("id").asLong();

        long futureExp = Instant.now().plusSeconds(3600).getEpochSecond();
        long pastExp = Instant.now().minusSeconds(60).getEpochSecond();
        String tokenA = jwtFor(a, futureExp);
        String tokenB = jwtFor(b, futureExp);
        String tokenC = jwtFor(c, futureExp);
        String expiredTokenA = jwtFor(a, pastExp);

        WebSocketStompClient stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new MessageConverter() {
            @Override public Object fromMessage(Message<?> message, Class<?> targetClass) {
                Object raw = message.getPayload();
                return raw instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(raw);
            }
            @Override public Message<?> toMessage(Object payload, MessageHeaders headers) { return null; }
        });

        List<StompSession> openSessions = new ArrayList<>();
        try {
            // 1. Missing Authorization header is rejected.
            CompletableFuture<Throwable> noAuthErr = new CompletableFuture<>();
            assertThatThrownBy(() -> connectStomp(stompClient, null, noAuthErr)).isInstanceOf(Exception.class);

            // 2. Expired JWT is rejected.
            CompletableFuture<Throwable> expiredErr = new CompletableFuture<>();
            assertThatThrownBy(() -> connectStomp(stompClient, expiredTokenA, expiredErr)).isInstanceOf(Exception.class);

            // 3. Subscribing to an unauthorized topic disconnects / triggers STOMP error.
            CompletableFuture<Throwable> badSubErr = new CompletableFuture<>();
            StompSession badSubSession = connectStomp(stompClient, tokenC, badSubErr);
            openSessions.add(badSubSession);
            badSubSession.subscribe("/queue/inbox", new StompFrameHandler() {
                @Override public Type getPayloadType(StompHeaders headers) { return String.class; }
                @Override public void handleFrame(StompHeaders headers, Object payload) {}
            });
            assertThat(badSubErr.get(5, TimeUnit.SECONDS)).isNotNull();

            // 4. Valid sessions for A, B, and outsider C subscribe to /user/queue/inbox.
            BlockingQueue<String> eventsA = new LinkedBlockingQueue<>();
            BlockingQueue<String> eventsB = new LinkedBlockingQueue<>();
            BlockingQueue<String> eventsC = new LinkedBlockingQueue<>();
            CompletableFuture<Throwable> errA = new CompletableFuture<>();
            CompletableFuture<Throwable> errB = new CompletableFuture<>();
            CompletableFuture<Throwable> errC = new CompletableFuture<>();

            StompSession sessionA = connectStomp(stompClient, tokenA, errA);
            StompSession sessionB = connectStomp(stompClient, tokenB, errB);
            StompSession sessionC = connectStomp(stompClient, tokenC, errC);
            openSessions.addAll(List.of(sessionA, sessionB, sessionC));

            sessionA.subscribe("/user/queue/inbox", new StompFrameHandler() {
                @Override public Type getPayloadType(StompHeaders headers) { return String.class; }
                @Override public void handleFrame(StompHeaders headers, Object payload) { eventsA.add(String.valueOf(payload)); }
            });
            sessionB.subscribe("/user/queue/inbox", new StompFrameHandler() {
                @Override public Type getPayloadType(StompHeaders headers) { return String.class; }
                @Override public void handleFrame(StompHeaders headers, Object payload) { eventsB.add(String.valueOf(payload)); }
            });
            sessionC.subscribe("/user/queue/inbox", new StompFrameHandler() {
                @Override public Type getPayloadType(StompHeaders headers) { return String.class; }
                @Override public void handleFrame(StompHeaders headers, Object payload) { eventsC.add(String.valueOf(payload)); }
            });
            // Wait briefly for SimpleBroker to register subscriptions before REST send.
            Thread.sleep(200);

            String msgPath = "messaging/conversations/" + thread + "/messages";
            JsonNode sent = call(a, "POST", msgPath, Map.of("body", "Live hello", "clientMessageId", UUID.randomUUID().toString()), 200);
            long messageId = sent.get("id").asLong();

            String payloadA = eventsA.poll(5, TimeUnit.SECONDS);
            String payloadB = eventsB.poll(5, TimeUnit.SECONDS);
            String payloadC = eventsC.poll(400, TimeUnit.MILLISECONDS);

            assertThat(errA.getNow(null)).isNull();
            assertThat(errB.getNow(null)).isNull();
            assertThat(errC.getNow(null)).isNull();
            assertThat(payloadA).isNotNull();
            assertThat(payloadB).isNotNull();
            assertThat(mapper.readTree(payloadA).get("conversationId").asLong()).isEqualTo(thread);
            assertThat(mapper.readTree(payloadB).get("conversationId").asLong()).isEqualTo(thread);
            assertThat(payloadC).isNull();

            // 5. Reporting and hiding a private message pushes live update to both participants and blanks body.
            call(b, "POST", "social/reports", Map.of("kind", "MESSAGE", "targetId", messageId, "reason", "Abusive DM"), 204);
            JsonNode modReports = call(mod, "GET", "social/reports?reviewed=false", null, 200);
            long reportId = -1;
            for (JsonNode r : modReports) {
                if ("MESSAGE".equals(r.get("kind").asText()) && r.get("targetId").asLong() == messageId) {
                    assertThat(r.get("body").asText()).isEqualTo("Live hello");
                    reportId = r.get("id").asLong();
                }
            }
            assertThat(reportId).isPositive();

            call(mod, "PUT", "social/reports/" + reportId + "/hide", null, 204);
            assertThat(eventsA.poll(5, TimeUnit.SECONDS)).contains(Long.toString(thread));
            assertThat(eventsB.poll(5, TimeUnit.SECONDS)).contains(Long.toString(thread));

            JsonNode historyAfterHide = call(b, "GET", msgPath, null, 200);
            assertThat(historyAfterHide.get(0).get("hidden").asBoolean()).isTrue();
            assertThat(historyAfterHide.get(0).get("body").asText()).isEmpty();

            // 6. Restricted user is rejected on STOMP CONNECT.
            User userC = users.findById(c).orElseThrow();
            userC.setRestricted(true);
            users.save(userC);
            CompletableFuture<Throwable> restrictedErr = new CompletableFuture<>();
            assertThatThrownBy(() -> connectStomp(stompClient, tokenC, restrictedErr)).isInstanceOf(Exception.class);
        } finally {
            for (StompSession s : openSessions) {
                if (s != null && s.isConnected()) {
                    try { s.disconnect(); } catch (Exception ignored) {}
                }
            }
            stompClient.stop();
        }
    }

    @Test void postSearchMatchesBodyJobAndAuthorRespectingBlocksHiddenAndWildcards() {
        long mod = member("SearchMod", Role.MODERATOR);
        User userB = users.findById(b).orElseThrow();
        userB.setRole(Role.RECRUITER);
        users.save(userB);

        Job job = new Job();
        job.setTitle("React TypeScript Intern");
        job.setCompany("MSC Labs");
        job.setRecruiter(userB);
        job.setStatus(JobStatus.APPROVED);
        job.setHidden(false);
        job.setApplicationDeadline(LocalDate.now().plusDays(10));
        job = jobs.save(job);

        long javaPost = call(a, "POST", "social/posts", Map.of("body", "Looking for JavaSpringUnique mentor"), 200).get("id").asLong();
        long jobPost = call(b, "POST", "social/posts", Map.of("body", "Apply soon for this opening", "jobId", job.getId()), 200).get("id").asLong();
        call(c, "POST", "social/posts", Map.of("body", "BlockedSecretPhrase from Chi"), 200);
        long spamPost = call(b, "POST", "social/posts", Map.of("body", "Spam JavaSpringUnique hidden"), 200).get("id").asLong();

        call(a, "POST", "social/reports", Map.of("kind", "POST", "targetId", spamPost, "reason", "Spam"), 204);
        long spamReport = -1;
        for (JsonNode r : call(mod, "GET", "social/reports?reviewed=false", null, 200)) {
            if (r.get("targetId").asLong() == spamPost) spamReport = r.get("id").asLong();
        }
        assertThat(spamReport).isPositive();
        call(mod, "PUT", "social/reports/" + spamReport + "/hide", null, 204);
        call(a, "PUT", "social/blocks/" + c, null, 204);

        JsonNode byBody = call(a, "GET", "social/posts?scope=discover&search=javaspringunique", null, 200);
        assertThat(byBody).hasSize(1);
        assertThat(byBody.get(0).get("id").asLong()).isEqualTo(javaPost);

        JsonNode byJob = call(a, "GET", "social/posts?scope=discover&search=TypeScript", null, 200);
        assertThat(byJob).hasSize(1);
        assertThat(byJob.get(0).get("id").asLong()).isEqualTo(jobPost);

        JsonNode byAuthor = call(a, "GET", "social/posts?scope=discover&search=Bao", null, 200);
        assertThat(byAuthor).anySatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(jobPost));
        assertThat(byAuthor).noneSatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(javaPost));

        assertThat(call(a, "GET", "social/posts?scope=discover&search=BlockedSecretPhrase", null, 200)).isEmpty();
        assertThat(call(a, "GET", "social/posts?scope=discover&search=%25", null, 200)).isEmpty();
        assertThat(call(a, "GET", "social/posts?scope=discover&search=_", null, 200)).isEmpty();

        for (int i = 1; i <= 27; i++) {
            jdbc.update("insert into social.posts(author_id,body,shared_job) values(?,?,false)", a, "PaginatedSearchTerm #" + i);
        }
        JsonNode page1 = call(a, "GET", "social/posts?scope=discover&search=PaginatedSearchTerm", null, 200);
        assertThat(page1).hasSize(25);
        long cursor = page1.get(24).get("id").asLong();
        JsonNode page2 = call(a, "GET", "social/posts?scope=discover&search=PaginatedSearchTerm&before=" + cursor, null, 200);
        assertThat(page2).hasSize(2);
    }

    @Test void memberProfileIncludesPublicVisualMetadataAndAuthorPostFilterRespectsBlocks() {
        User userB = users.findById(b).orElseThrow();
        userB.setThemeColor("#0ea5e9");
        userB.setMemberExpireAt(java.time.LocalDateTime.now().plusDays(15));
        users.save(userB);

        JsonNode profile = call(a, "GET", "social/profiles/" + b, null, 200);
        assertThat(profile.path("themeColor").asText()).isEqualTo("#0ea5e9");
        assertThat(profile.path("isMember").asBoolean()).isTrue();
        assertThat(profile.has("email") || profile.has("phoneNumber") || profile.has("dob") || profile.has("cvList")).isFalse();

        call(a, "POST", "social/posts", Map.of("body", "Post from Alice"), 200);
        long firstB = call(b, "POST", "social/posts", Map.of("body", "First from Bao"), 200).get("id").asLong();
        long secondB = call(b, "POST", "social/posts", Map.of("body", "Second from Bao"), 200).get("id").asLong();

        JsonNode authorPosts = call(a, "GET", "social/posts?authorId=" + b, null, 200);
        assertThat(authorPosts).hasSize(2);
        assertThat(authorPosts.get(0).get("id").asLong()).isEqualTo(secondB);
        assertThat(authorPosts.get(0).get("body").asText()).isEqualTo("Second from Bao");
        assertThat(authorPosts.get(1).get("id").asLong()).isEqualTo(firstB);
        assertThat(authorPosts.get(1).get("body").asText()).isEqualTo("First from Bao");
        assertThat(authorPosts).noneSatisfy(p -> assertThat(p.get("authorId").asLong()).isEqualTo(a));

        JsonNode comment = call(a, "POST", "social/posts/" + secondB + "/comments", Map.of("body", "Nice update"), 200);
        assertThat(comment.has("avatarUrl")).isTrue();

        call(a, "PUT", "social/blocks/" + b, null, 204);
        call(a, "GET", "social/profiles/" + b, null, 404);
        assertThat(call(a, "GET", "social/posts?authorId=" + b, null, 200)).isEmpty();
    }

    @Test void visibilityAndCommentPoliciesAreEnforcedOnPostsAndComments() {
        connect(); // a and b are connected; c is not connected to a.

        long onlyMeId = call(a, "POST", "social/posts", Map.of(
                "body", "Private journal entry",
                "visibility", "ONLY_ME",
                "commentPolicy", "EVERYONE"
        ), 200).get("id").asLong();

        long connectionsOnlyId = call(a, "POST", "social/posts", Map.of(
                "body", "Connections update",
                "visibility", "CONNECTIONS",
                "commentPolicy", "CONNECTIONS"
        ), 200).get("id").asLong();

        long publicDisabledCommentsId = call(a, "POST", "social/posts", Map.of(
                "body", "Public announcement no replies",
                "visibility", "PUBLIC",
                "commentPolicy", "DISABLED"
        ), 200).get("id").asLong();

        long publicConnectionsCommentsId = call(a, "POST", "social/posts", Map.of(
                "body", "Public post, connections comment",
                "visibility", "PUBLIC",
                "commentPolicy", "CONNECTIONS"
        ), 200).get("id").asLong();

        // ONLY_ME visible strictly to author.
        assertThat(call(a, "GET", "social/posts/" + onlyMeId, null, 200).path("visibility").asText()).isEqualTo("ONLY_ME");
        call(b, "GET", "social/posts/" + onlyMeId, null, 404);
        call(c, "GET", "social/posts/" + onlyMeId, null, 404);
        assertThat(call(b, "GET", "social/posts?scope=discover&search=Private+journal+entry", null, 200)).isEmpty();

        // CONNECTIONS visible to author and connected peer b, hidden from c.
        assertThat(call(b, "GET", "social/posts/" + connectionsOnlyId, null, 200).path("canComment").asBoolean()).isTrue();
        call(c, "GET", "social/posts/" + connectionsOnlyId, null, 404);
        assertThat(call(c, "GET", "social/posts?authorId=" + a, null, 200))
                .noneSatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(connectionsOnlyId));

        // DISABLED comment policy blocks even author and connections.
        assertThat(call(a, "GET", "social/posts/" + publicDisabledCommentsId, null, 200).path("canComment").asBoolean()).isFalse();
        call(a, "POST", "social/posts/" + publicDisabledCommentsId + "/comments", Map.of("body", "Author blocked"), 403);
        call(b, "POST", "social/posts/" + publicDisabledCommentsId + "/comments", Map.of("body", "Peer blocked"), 403);

        // CONNECTIONS comment policy allows author and b, denies c.
        assertThat(call(c, "GET", "social/posts/" + publicConnectionsCommentsId, null, 200).path("canComment").asBoolean()).isFalse();
        call(c, "POST", "social/posts/" + publicConnectionsCommentsId + "/comments", Map.of("body", "Stranger comment"), 403);
        call(b, "POST", "social/posts/" + publicConnectionsCommentsId + "/comments", Map.of("body", "Connected comment"), 200);
        call(a, "POST", "social/posts/" + publicConnectionsCommentsId + "/comments", Map.of("body", "Author comment"), 200);
    }

    @Test void singleDraftPerUserAndScheduledPostsLifecycle() {
        // Initially no draft (204).
        call(a, "GET", "social/draft", null, 204);

        // Save draft #1, then overwrite with draft #2 -> strictly 1 row per user.
        JsonNode draft1 = call(a, "PUT", "social/draft", Map.of(
                "body", "First draft text",
                "visibility", "CONNECTIONS",
                "commentPolicy", "DISABLED"
        ), 200);
        assertThat(draft1.path("body").asText()).isEqualTo("First draft text");
        assertThat(draft1.path("visibility").asText()).isEqualTo("CONNECTIONS");

        call(a, "PUT", "social/draft", Map.of(
                "body", "Updated single draft",
                "visibility", "ONLY_ME",
                "commentPolicy", "CONNECTIONS"
        ), 200);

        JsonNode fetchedDraft = call(a, "GET", "social/draft", null, 200);
        assertThat(fetchedDraft.path("body").asText()).isEqualTo("Updated single draft");
        assertThat(fetchedDraft.path("visibility").asText()).isEqualTo("ONLY_ME");
        assertThat(jdbc.queryForObject("select count(*) from social.post_drafts where author_id = ?", Integer.class, a)).isEqualTo(1);

        // Publishing with clearDraft=true removes the draft.
        call(a, "POST", "social/posts", Map.of("body", "Published from draft", "clearDraft", true), 200);
        call(a, "GET", "social/draft", null, 204);

        // Deleting a draft works cleanly.
        call(a, "PUT", "social/draft", Map.of("body", "Disposable draft"), 200);
        call(a, "DELETE", "social/draft", null, 204);
        call(a, "GET", "social/draft", null, 204);

        // Past schedule is rejected.
        String pastTime = LocalDateTime.now().minusMinutes(5).withNano(0).toString();
        call(a, "POST", "social/posts", Map.of("body", "Too late", "scheduledAt", pastTime), 400);

        // Future schedule stays hidden from others and discover feed, visible only in author's scheduled scope.
        String futureTime = LocalDateTime.now().plusHours(2).withNano(0).toString();
        long scheduledId = call(a, "POST", "social/posts", Map.of(
                "body", "Scheduled launch post",
                "visibility", "PUBLIC",
                "scheduledAt", futureTime
        ), 200).get("id").asLong();

        assertThat(call(a, "GET", "social/posts?scope=scheduled", null, 200))
                .anySatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(scheduledId));
        assertThat(call(b, "GET", "social/posts?scope=discover", null, 200))
                .noneSatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(scheduledId));
        call(b, "GET", "social/posts/" + scheduledId, null, 404);
        call(a, "PUT", "social/posts/" + scheduledId + "/like", null, 403);

        // Publish-now makes the scheduled post live immediately.
        JsonNode live = call(a, "POST", "social/posts/" + scheduledId + "/publish-now", null, 200);
        assertThat(live.path("scheduledAt").isNull()).isTrue();
        assertThat(call(a, "GET", "social/posts?scope=scheduled", null, 200))
                .noneSatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(scheduledId));
        assertThat(call(b, "GET", "social/posts/" + scheduledId, null, 200).path("body").asText())
                .isEqualTo("Scheduled launch post");
    }

    private JsonNode uploadMedia(long who, String kind, String fileName, String contentType, byte[] bytes, int expectedStatus) {
        var body = new org.springframework.util.LinkedMultiValueMap<String, Object>();
        var resource = new org.springframework.core.io.ByteArrayResource(bytes) {
            @Override public String getFilename() { return fileName; }
        };
        var partHeaders = new org.springframework.http.HttpHeaders();
        partHeaders.setContentType(org.springframework.http.MediaType.parseMediaType(contentType));
        body.add("file", new org.springframework.http.HttpEntity<>(resource, partHeaders));
        body.add("kind", kind);
        return http.post().uri("/api/social/media")
                .header("Authorization", "Bearer user-" + who)
                .contentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .exchange((req, res) -> {
                    String payload = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
                    assertThat(res.getStatusCode().value()).as("upload %s %s: %s", kind, fileName, payload).isEqualTo(expectedStatus);
                    return payload.isBlank() ? mapper.nullNode() : mapper.readTree(payload);
                });
    }

    @Test void mediaUploadsEnforceLimitsSupportStreamingAndAttachToPosts() {
        // Reject oversized image (>5MB) and invalid image MIME.
        uploadMedia(a, "IMAGE", "huge.png", "image/png", new byte[5 * 1024 * 1024 + 10], 400);
        uploadMedia(a, "IMAGE", "fake.txt", "text/plain", "not-an-image".getBytes(StandardCharsets.UTF_8), 400);
        // Reject oversized file (>10MB).
        uploadMedia(a, "FILE", "huge.bin", "application/octet-stream", new byte[10 * 1024 * 1024 + 10], 400);

        // Upload valid image, video, and arbitrary file.
        JsonNode img = uploadMedia(a, "IMAGE", "photo.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4}, 200);
        JsonNode vid = uploadMedia(a, "VIDEO", "clip.mp4", "video/mp4", "0123456789abcdefghij".getBytes(StandardCharsets.UTF_8), 200);
        JsonNode doc = uploadMedia(a, "FILE", "notes.csv", "text/csv", "col1,col2\n1,2".getBytes(StandardCharsets.UTF_8), 200);

        // Verify Range streaming on video (206) and attachment download header on file.
        http.get().uri(vid.get("url").asText()).header("Range", "bytes=0-9").exchange((req, res) -> {
            assertThat(res.getStatusCode().value()).isEqualTo(206);
            assertThat(res.getBody().readAllBytes()).hasSize(10);
            return null;
        });
        http.get().uri(doc.get("url").asText()).exchange((req, res) -> {
            assertThat(res.getStatusCode().value()).isEqualTo(200);
            assertThat(res.getHeaders().getFirst("Content-Disposition")).contains("attachment");
            return null;
        });

        // Media-only post (empty body) succeeds with hydrated attachments.
        List<Map<String, Object>> attachments = List.of(
                Map.of("kind", "IMAGE", "url", img.get("url").asText(), "fileName", "photo.png", "contentType", "image/png", "sizeBytes", 8),
                Map.of("kind", "VIDEO", "url", vid.get("url").asText(), "fileName", "clip.mp4", "contentType", "video/mp4", "sizeBytes", 20),
                Map.of("kind", "FILE", "url", doc.get("url").asText(), "fileName", "notes.csv", "contentType", "text/csv", "sizeBytes", 13)
        );
        JsonNode mediaPost = call(a, "POST", "social/posts", Map.of("body", "", "attachments", attachments), 200);
        assertThat(mediaPost.path("body").asText()).isEmpty();
        assertThat(mediaPost.path("attachments")).hasSize(3);
        assertThat(mediaPost.path("attachments").get(0).path("kind").asText()).isEqualTo("IMAGE");
        assertThat(mediaPost.path("attachments").get(1).path("kind").asText()).isEqualTo("VIDEO");
        assertThat(mediaPost.path("attachments").get(2).path("kind").asText()).isEqualTo("FILE");

        // Up to 5 combined attachments across IMAGE/VIDEO/FILE succeed; 6 combined attachments are rejected.
        List<Map<String, Object>> fiveMixed = List.of(
                Map.of("kind", "IMAGE", "url", img.get("url").asText(), "fileName", "i1.png", "contentType", "image/png", "sizeBytes", 8),
                Map.of("kind", "IMAGE", "url", img.get("url").asText(), "fileName", "i2.png", "contentType", "image/png", "sizeBytes", 8),
                Map.of("kind", "VIDEO", "url", vid.get("url").asText(), "fileName", "v1.mp4", "contentType", "video/mp4", "sizeBytes", 20),
                Map.of("kind", "VIDEO", "url", vid.get("url").asText(), "fileName", "v2.mp4", "contentType", "video/mp4", "sizeBytes", 20),
                Map.of("kind", "FILE", "url", doc.get("url").asText(), "fileName", "d1.csv", "contentType", "text/csv", "sizeBytes", 13)
        );
        JsonNode fivePost = call(a, "POST", "social/posts", Map.of("body", "Five mixed attachments", "attachments", fiveMixed), 200);
        assertThat(fivePost.path("attachments")).hasSize(5);

        List<Map<String, Object>> sixMixed = new ArrayList<>(fiveMixed);
        sixMixed.add(Map.of("kind", "FILE", "url", doc.get("url").asText(), "fileName", "d2.csv", "contentType", "text/csv", "sizeBytes", 13));
        call(a, "POST", "social/posts", Map.of("body", "Six attachments", "attachments", sixMixed), 400);
    }

    private JsonNode uploadMessageMedia(long who, String kind, String fileName, String contentType, byte[] bytes, int expectedStatus) {
        var body = new org.springframework.util.LinkedMultiValueMap<String, Object>();
        var resource = new org.springframework.core.io.ByteArrayResource(bytes) {
            @Override public String getFilename() { return fileName; }
        };
        var partHeaders = new org.springframework.http.HttpHeaders();
        partHeaders.setContentType(org.springframework.http.MediaType.parseMediaType(contentType));
        body.add("file", new org.springframework.http.HttpEntity<>(resource, partHeaders));
        body.add("kind", kind);
        return http.post().uri("/api/messaging/media")
                .header("Authorization", "Bearer user-" + who)
                .contentType(org.springframework.http.MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .exchange((req, res) -> {
                    String payload = new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8);
                    assertThat(res.getStatusCode().value()).as("msg upload %s %s: %s", kind, fileName, payload).isEqualTo(expectedStatus);
                    return payload.isBlank() ? mapper.nullNode() : mapper.readTree(payload);
                });
    }

    @Test void directMessagesSupportSingleAttachmentUpToTwoMegabytesAndMaskWhenHidden() {
        connect();
        long threadId = call(a, "POST", "messaging/conversations/" + b, null, 200).get("id").asLong();

        // Reject >2MB image/file and reject VIDEO on messaging media upload.
        uploadMessageMedia(a, "IMAGE", "big.png", "image/png", new byte[2 * 1024 * 1024 + 5], 400);
        uploadMessageMedia(a, "FILE", "big.pdf", "application/pdf", new byte[2 * 1024 * 1024 + 5], 400);
        uploadMessageMedia(a, "VIDEO", "clip.mp4", "video/mp4", "video-bytes".getBytes(StandardCharsets.UTF_8), 400);

        // Upload valid <=2MB image and file.
        JsonNode img = uploadMessageMedia(a, "IMAGE", "shot.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3, 4}, 200);
        JsonNode file = uploadMessageMedia(a, "FILE", "resume.pdf", "application/pdf", "%PDF-1.4 sample".getBytes(StandardCharsets.UTF_8), 200);

        // Reject forged oversized or VIDEO attachment directly on message send.
        call(a, "POST", "messaging/conversations/" + threadId + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "bad size",
                "attachment", Map.of("kind", "FILE", "url", file.get("url").asText(), "fileName", "big.pdf", "contentType", "application/pdf", "sizeBytes", 2 * 1024 * 1024 + 1)
        ), 400);
        call(a, "POST", "messaging/conversations/" + threadId + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "bad kind",
                "attachment", Map.of("kind", "VIDEO", "url", file.get("url").asText(), "fileName", "v.mp4", "contentType", "video/mp4", "sizeBytes", 100)
        ), 400);

        // Attachment-only message (blank body) succeeds and is idempotent on retry.
        String clientId = UUID.randomUUID().toString();
        Map<String, Object> imgPayload = Map.of(
                "clientMessageId", clientId,
                "body", "",
                "attachment", Map.of("kind", "IMAGE", "url", img.get("url").asText(), "fileName", "shot.png", "contentType", "image/png", "sizeBytes", 8)
        );
        JsonNode sentImg = call(a, "POST", "messaging/conversations/" + threadId + "/messages", imgPayload, 200);
        JsonNode retriedImg = call(a, "POST", "messaging/conversations/" + threadId + "/messages", imgPayload, 200);
        assertThat(retriedImg.get("id").asLong()).isEqualTo(sentImg.get("id").asLong());
        assertThat(sentImg.path("body").asText()).isEmpty();
        assertThat(sentImg.path("attachment").path("kind").asText()).isEqualTo("IMAGE");
        assertThat(sentImg.path("attachment").path("fileName").asText()).isEqualTo("shot.png");

        // Text + file message succeeds and is visible in peer history.
        JsonNode sentFile = call(a, "POST", "messaging/conversations/" + threadId + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "Here is my CV 📄",
                "attachment", Map.of("kind", "FILE", "url", file.get("url").asText(), "fileName", "resume.pdf", "contentType", "application/pdf", "sizeBytes", 15)
        ), 200);
        assertThat(sentFile.path("attachment").path("kind").asText()).isEqualTo("FILE");

        JsonNode history = call(b, "GET", "messaging/conversations/" + threadId + "/messages", null, 200);
        assertThat(history).hasSize(2);
        assertThat(history.get(0).path("attachment").path("fileName").asText()).isEqualTo("resume.pdf");
        assertThat(history.get(1).path("attachment").path("fileName").asText()).isEqualTo("shot.png");

        // Hiding a reported message masks both body and attachment.
        long mod = member("Mod", Role.MODERATOR);
        call(b, "POST", "social/reports", Map.of("kind", "MESSAGE", "targetId", sentImg.get("id").asLong(), "reason", "Inappropriate image"), 204);
        JsonNode reports = call(mod, "GET", "social/reports?reviewed=false", null, 200);
        long reportId = reports.get(0).get("id").asLong();
        assertThat(reports.get(0).path("body").asText()).isEqualTo("shot.png");
        call(mod, "PUT", "social/reports/" + reportId + "/hide", null, 204);

        JsonNode afterHide = call(b, "GET", "messaging/conversations/" + threadId + "/messages", null, 200);
        JsonNode hiddenMsg = afterHide.get(1);
        assertThat(hiddenMsg.path("hidden").asBoolean()).isTrue();
        assertThat(hiddenMsg.path("body").asText()).isEmpty();
        assertThat(hiddenMsg.path("attachment").isNull()).isTrue();
    }

    @Test void commentLikesRepliesAndConnectedOnlyMentions() {
        connect(); // a and b are connected; c is not connected to either.
        long postId = call(a, "POST", "social/posts", Map.of("body", "Post for rich comments"), 200).get("id").asLong();

        // Mentioning a non-connected user or self is strictly forbidden (403).
        call(a, "POST", "social/posts/" + postId + "/comments", Map.of(
                "body", "Hey @Chi",
                "mentionIds", List.of(c)
        ), 403);
        call(a, "POST", "social/posts/" + postId + "/comments", Map.of(
                "body", "Tagging myself",
                "mentionIds", List.of(a)
        ), 403);

        // Mentioning a connected user succeeds and records SOCIAL_MENTION notification.
        JsonNode rootComment = call(a, "POST", "social/posts/" + postId + "/comments", Map.of(
                "body", "Check this out @Bao 🎉",
                "mentionIds", List.of(b)
        ), 200);
        long rootId = rootComment.get("id").asLong();
        assertThat(rootComment.path("mentions")).hasSize(1);
        assertThat(rootComment.path("mentions").get(0).get("userId").asLong()).isEqualTo(b);
        assertThat(notifications.findAll()).anySatisfy(n -> {
            assertThat(n.getUser().getId()).isEqualTo(b);
            assertThat(n.getType()).isEqualTo("SOCIAL_MENTION");
            assertThat(n.getMessage()).isEqualTo(Long.toString(postId));
        });

        // Like & unlike comment (idempotent).
        call(b, "PUT", "social/comments/" + rootId + "/like", null, 204);
        call(b, "PUT", "social/comments/" + rootId + "/like", null, 204);
        JsonNode commentsForB = call(b, "GET", "social/posts/" + postId + "/comments", null, 200);
        assertThat(commentsForB).hasSize(1);
        assertThat(commentsForB.get(0).path("likes").asLong()).isEqualTo(1);
        assertThat(commentsForB.get(0).path("liked").asBoolean()).isTrue();

        call(b, "DELETE", "social/comments/" + rootId + "/like", null, 204);
        assertThat(call(b, "GET", "social/posts/" + postId + "/comments", null, 200).get(0).path("likes").asLong()).isZero();

        // Reply to top-level comment, and reply to a reply (flattened under root comment).
        JsonNode reply1 = call(b, "POST", "social/posts/" + postId + "/comments", Map.of(
                "body", "Thanks @Alice!",
                "parentId", rootId,
                "mentionIds", List.of(a)
        ), 200);
        long reply1Id = reply1.get("id").asLong();
        assertThat(reply1.get("parentId").asLong()).isEqualTo(rootId);

        JsonNode reply2 = call(c, "POST", "social/posts/" + postId + "/comments", Map.of(
                "body", "Nested reply flattened",
                "parentId", reply1Id
        ), 200);
        assertThat(reply2.get("parentId").asLong()).isEqualTo(rootId);

        // Likes on replies work and replies appear in chronological order under the parent comment.
        call(a, "PUT", "social/comments/" + reply1Id + "/like", null, 204);
        JsonNode thread = call(a, "GET", "social/posts/" + postId + "/comments", null, 200);
        assertThat(thread).hasSize(1);
        assertThat(thread.get(0).path("replyCount").asLong()).isEqualTo(2);
        assertThat(thread.get(0).path("replies")).hasSize(2);
        assertThat(thread.get(0).path("replies").get(0).get("id").asLong()).isEqualTo(reply1Id);
        assertThat(thread.get(0).path("replies").get(0).path("likes").asLong()).isEqualTo(1);
        assertThat(thread.get(0).path("replies").get(0).path("liked").asBoolean()).isTrue();
        assertThat(thread.get(0).path("replies").get(1).get("id").asLong()).isEqualTo(reply2.get("id").asLong());
        assertThat(call(a, "GET", "social/posts/" + postId, null, 200).path("comments").asLong()).isEqualTo(3);

        // Liking a comment on an ONLY_ME post is blocked for other users.
        long privatePostId = call(a, "POST", "social/posts", Map.of("body", "Secret", "visibility", "ONLY_ME"), 200).get("id").asLong();
        long privateCommentId = call(a, "POST", "social/posts/" + privatePostId + "/comments", Map.of("body", "Note"), 200).get("id").asLong();
        call(b, "PUT", "social/comments/" + privateCommentId + "/like", null, 404);
    }

    @Test void postSharingRespectsVisibilityFlattensRepostsAndPopulatesPersonalFeedTab() {
        connect(); // a and b are connected; c is not connected to a or b.

        long aPublicId = call(a, "POST", "social/posts", Map.of("body", "Alice public article"), 200).get("id").asLong();
        long aConnOnlyId = call(a, "POST", "social/posts", Map.of("body", "Alice connections secret", "visibility", "CONNECTIONS"), 200).get("id").asLong();
        long aPrivateId = call(a, "POST", "social/posts", Map.of("body", "Alice private only me", "visibility", "ONLY_ME"), 200).get("id").asLong();
        long aScheduledId = call(a, "POST", "social/posts", Map.of(
                "body", "Future launch",
                "scheduledAt", LocalDateTime.now().plusHours(2).withNano(0).toString()
        ), 200).get("id").asLong();

        // Cannot share posts you cannot view on your feed, nor future-scheduled posts.
        call(c, "POST", "social/posts/" + aConnOnlyId + "/share", Map.of("body", "Sneaky"), 404);
        call(b, "POST", "social/posts/" + aPrivateId + "/share", Map.of("body", "Sneaky"), 404);
        call(a, "POST", "social/posts/" + aScheduledId + "/share", Map.of("body", "Too early"), 403);

        // b shares a's public post with optional caption -> increments shares & sends SOCIAL_SHARE notice.
        JsonNode bSharePublic = call(b, "POST", "social/posts/" + aPublicId + "/share", Map.of(
                "body", "Great read!",
                "visibility", "PUBLIC",
                "commentPolicy", "EVERYONE"
        ), 200);
        long bSharePublicId = bSharePublic.get("id").asLong();
        assertThat(bSharePublic.path("hasSharedPost").asBoolean()).isTrue();
        assertThat(bSharePublic.path("sharedPostId").asLong()).isEqualTo(aPublicId);
        assertThat(bSharePublic.path("sharedPost").path("body").asText()).isEqualTo("Alice public article");
        assertThat(call(a, "GET", "social/posts/" + aPublicId, null, 200).path("shares").asLong()).isEqualTo(1);
        assertThat(notifications.findAll()).anySatisfy(n -> {
            assertThat(n.getUser().getId()).isEqualTo(a);
            assertThat(n.getType()).isEqualTo("SOCIAL_SHARE");
            assertThat(n.getMessage()).isEqualTo(Long.toString(bSharePublicId));
        });

        // c re-shares b's shared post (blank caption) -> flattens to original aPublicId!
        JsonNode cReshare = call(c, "POST", "social/posts/" + bSharePublicId + "/share", Map.of("body", ""), 200);
        assertThat(cReshare.path("sharedPostId").asLong()).isEqualTo(aPublicId);
        assertThat(cReshare.path("body").asText()).isEmpty();
        assertThat(call(a, "GET", "social/posts/" + aPublicId, null, 200).path("shares").asLong()).isEqualTo(2);

        // b shares a's CONNECTIONS-only post publicly: b & a see embedded original, stranger c sees unavailable placeholder.
        long bShareConnId = call(b, "POST", "social/posts/" + aConnOnlyId + "/share", Map.of("body", "Sharing to wall"), 200).get("id").asLong();
        assertThat(call(b, "GET", "social/posts/" + bShareConnId, null, 200).path("sharedPost").path("id").asLong()).isEqualTo(aConnOnlyId);
        JsonNode cView = call(c, "GET", "social/posts/" + bShareConnId, null, 200);
        assertThat(cView.path("hasSharedPost").asBoolean()).isTrue();
        assertThat(cView.path("sharedPost").isNull()).isTrue();

        // b creates one own post too; scope=mine for b returns ONLY b's own posts and b's shared posts (not a's or c's).
        long bOwnId = call(b, "POST", "social/posts", Map.of("body", "Bao original update"), 200).get("id").asLong();
        JsonNode bMine = call(b, "GET", "social/posts?scope=mine", null, 200);
        assertThat(bMine).hasSize(3);
        assertThat(bMine).allSatisfy(p -> assertThat(p.get("authorId").asLong()).isEqualTo(b));
        assertThat(bMine.get(0).get("id").asLong()).isEqualTo(bOwnId);
        assertThat(bMine.get(1).get("id").asLong()).isEqualTo(bShareConnId);
        assertThat(bMine.get(2).get("id").asLong()).isEqualTo(bSharePublicId);

        // Deleting the original post leaves the share intact with hasSharedPost=true and sharedPost=null.
        call(a, "DELETE", "social/posts/" + aPublicId, null, 204);
        JsonNode afterOriginalDeleted = call(b, "GET", "social/posts/" + bSharePublicId, null, 200);
        assertThat(afterOriginalDeleted.path("hasSharedPost").asBoolean()).isTrue();
        assertThat(afterOriginalDeleted.path("sharedPost").isNull()).isTrue();
    }

    @Test void savingAndUnsavingPostsRespectsVisibilityAndPopulatesSavedTab() {
        long publicPostId = call(a, "POST", "social/posts", Map.of("body", "Useful career tips"), 200).get("id").asLong();
        long privatePostId = call(a, "POST", "social/posts", Map.of("body", "Private diary", "visibility", "ONLY_ME"), 200).get("id").asLong();
        long scheduledPostId = call(a, "POST", "social/posts", Map.of(
                "body", "Scheduled tip",
                "scheduledAt", LocalDateTime.now().plusHours(2).withNano(0).toString()
        ), 200).get("id").asLong();

        // Cannot save invisible private post or unpublished future-scheduled post.
        call(b, "PUT", "social/posts/" + privatePostId + "/save", null, 404);
        call(a, "PUT", "social/posts/" + scheduledPostId + "/save", null, 403);

        // Saving a visible post is idempotent and lists in scope=saved with saved=true.
        call(b, "PUT", "social/posts/" + publicPostId + "/save", null, 204);
        call(b, "PUT", "social/posts/" + publicPostId + "/save", null, 204);

        JsonNode bSaved = call(b, "GET", "social/posts?scope=saved", null, 200);
        assertThat(bSaved).hasSize(1);
        assertThat(bSaved.get(0).get("id").asLong()).isEqualTo(publicPostId);
        assertThat(bSaved.get(0).path("saved").asBoolean()).isTrue();
        assertThat(call(a, "GET", "social/posts/" + publicPostId, null, 200).path("saved").asBoolean()).isFalse();

        // If author changes visibility to ONLY_ME, it disappears from b's saved tab.
        call(a, "PUT", "social/posts/" + publicPostId, Map.of("body", "Useful career tips", "visibility", "ONLY_ME"), 200);
        assertThat(call(b, "GET", "social/posts?scope=saved", null, 200)).isEmpty();

        // Author restores visibility; b unsaves it and it disappears from scope=saved cleanly.
        call(a, "PUT", "social/posts/" + publicPostId, Map.of("body", "Useful career tips", "visibility", "PUBLIC"), 200);
        assertThat(call(b, "GET", "social/posts?scope=saved", null, 200)).hasSize(1);
        call(b, "DELETE", "social/posts/" + publicPostId + "/save", null, 204);
        assertThat(call(b, "GET", "social/posts?scope=saved", null, 200)).isEmpty();
        assertThat(call(b, "GET", "social/posts/" + publicPostId, null, 200).path("saved").asBoolean()).isFalse();
    }

    @Test void directMessagesCanShareVisiblePostsAndRespectPrivacyAndModeration() {
        connect(); // a and b are connected; c is not connected to a.
        // Also connect b and c so b can message c.
        call(b, "PUT", "social/connections/" + c + "/invite", null, 204);
        call(c, "PUT", "social/connections/" + b + "/accept", null, 204);

        long threadAB = call(a, "POST", "messaging/conversations/" + b, null, 200).get("id").asLong();
        long threadBC = call(b, "POST", "messaging/conversations/" + c, null, 200).get("id").asLong();

        long publicPostId = call(a, "POST", "social/posts", Map.of("body", "Internship guide 2026"), 200).get("id").asLong();
        long connPostId = call(a, "POST", "social/posts", Map.of("body", "Alice connections-only tip", "visibility", "CONNECTIONS"), 200).get("id").asLong();
        long privatePostId = call(a, "POST", "social/posts", Map.of("body", "Alice secret", "visibility", "ONLY_ME"), 200).get("id").asLong();

        // b cannot share a's ONLY_ME post via DM.
        call(b, "POST", "messaging/conversations/" + threadBC + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "Check this",
                "sharedPostId", privatePostId
        ), 404);

        // a shares publicPostId to b with blank body (post-card-only DM) -> succeeds & hydrates sharedPost.
        JsonNode sent = call(a, "POST", "messaging/conversations/" + threadAB + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "",
                "sharedPostId", publicPostId
        ), 200);
        assertThat(sent.path("body").asText()).isEmpty();
        assertThat(sent.path("sharedPostId").asLong()).isEqualTo(publicPostId);
        assertThat(sent.path("sharedPost").path("body").asText()).isEqualTo("Internship guide 2026");

        // b shares a's CONNECTIONS-only post with c: b sees it in history, stranger c sees sharedPost=null (privacy preserved!).
        call(b, "POST", "messaging/conversations/" + threadBC + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "FYI",
                "sharedPostId", connPostId
        ), 200);
        JsonNode bViewBC = call(b, "GET", "messaging/conversations/" + threadBC + "/messages", null, 200);
        assertThat(bViewBC.get(0).path("sharedPost").path("id").asLong()).isEqualTo(connPostId);
        JsonNode cViewBC = call(c, "GET", "messaging/conversations/" + threadBC + "/messages", null, 200);
        assertThat(cViewBC.get(0).path("sharedPostId").asLong()).isEqualTo(connPostId);
        assertThat(cViewBC.get(0).path("sharedPost").isNull()).isTrue();

        // Moderation hiding the shared-post DM masks both sharedPostId and sharedPost.
        long mod = member("Mod", Role.MODERATOR);
        call(b, "POST", "social/reports", Map.of("kind", "MESSAGE", "targetId", sent.get("id").asLong(), "reason", "Spam share"), 204);
        long reportId = call(mod, "GET", "social/reports?reviewed=false", null, 200).get(0).get("id").asLong();
        call(mod, "PUT", "social/reports/" + reportId + "/hide", null, 204);

        JsonNode afterHide = call(b, "GET", "messaging/conversations/" + threadAB + "/messages", null, 200);
        assertThat(afterHide.get(0).path("hidden").asBoolean()).isTrue();
        assertThat(afterHide.get(0).path("sharedPostId").isNull()).isTrue();
        assertThat(afterHide.get(0).path("sharedPost").isNull()).isTrue();
    }

    @Test void messagingSupportsPresencePinLimitArchiveMuteReadStateSeenDeleteAndLikes() {
        presenceService.clearInMemoryForTests();
        // Connect a with 4 peers (b, c, d, e) to test the max-3 pin limit.
        long d = member("Dung");
        long e = member("Em");
        for (long peer : new long[]{b, c, d, e}) {
            call(a, "PUT", "social/connections/" + peer + "/invite", null, 204);
            call(peer, "PUT", "social/connections/" + a + "/accept", null, 204);
        }
        long tB = call(a, "POST", "messaging/conversations/" + b, null, 200).get("id").asLong();
        long tC = call(a, "POST", "messaging/conversations/" + c, null, 200).get("id").asLong();
        long tD = call(a, "POST", "messaging/conversations/" + d, null, 200).get("id").asLong();
        long tE = call(a, "POST", "messaging/conversations/" + e, null, 200).get("id").asLong();

        // Presence: connect b via simulated WS session -> a sees b online; disconnect -> offline with peerLastSeenAt.
        presenceService.markConnected(b, "sess-b-1");
        JsonNode inboxOnline = call(a, "GET", "messaging/conversations", null, 200);
        assertThat(inboxOnline).anySatisfy(item -> {
            assertThat(item.get("id").asLong()).isEqualTo(tB);
            assertThat(item.path("peerOnline").asBoolean()).isTrue();
            assertThat(item.path("peerLastSeenAt").isNull()).isFalse();
        });
        presenceService.markDisconnected("sess-b-1");
        JsonNode inboxOffline = call(a, "GET", "messaging/conversations", null, 200);
        assertThat(inboxOffline).anySatisfy(item -> {
            assertThat(item.get("id").asLong()).isEqualTo(tB);
            assertThat(item.path("peerOnline").asBoolean()).isFalse();
            assertThat(item.path("peerLastSeenAt").isNull()).isFalse();
        });

        // Pin up to 3 conversations -> 4th pin is rejected with 400.
        assertThat(call(a, "PUT", "messaging/conversations/" + tB + "/pin", Map.of("pinned", true), 200).path("pinned").asBoolean()).isTrue();
        assertThat(call(a, "PUT", "messaging/conversations/" + tC + "/pin", Map.of("pinned", true), 200).path("pinned").asBoolean()).isTrue();
        assertThat(call(a, "PUT", "messaging/conversations/" + tD + "/pin", Map.of("pinned", true), 200).path("pinned").asBoolean()).isTrue();
        call(a, "PUT", "messaging/conversations/" + tE + "/pin", Map.of("pinned", true), 400);

        // Archiving a pinned chat automatically unpins it and frees a pin slot.
        JsonNode archivedD = call(a, "PUT", "messaging/conversations/" + tD + "/archive", Map.of("archived", true), 200);
        assertThat(archivedD.path("archived").asBoolean()).isTrue();
        assertThat(archivedD.path("pinned").asBoolean()).isFalse();
        assertThat(call(a, "PUT", "messaging/conversations/" + tE + "/pin", Map.of("pinned", true), 200).path("pinned").asBoolean()).isTrue();

        // Mute / unmute conversation.
        assertThat(call(a, "PUT", "messaging/conversations/" + tB + "/mute", Map.of("muted", true), 200).path("muted").asBoolean()).isTrue();
        assertThat(call(a, "PUT", "messaging/conversations/" + tB + "/mute", Map.of("muted", false), 200).path("muted").asBoolean()).isFalse();

        // Send message, verify seen status (peerReadId), mark unread/read, and double-click message like.
        long msg1 = call(a, "POST", "messaging/conversations/" + tB + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "Hello Bao!"
        ), 200).get("id").asLong();

        // Before b reads, a sees peerReadId == 0.
        assertThat(call(a, "GET", "messaging/conversations", null, 200))
                .anySatisfy(item -> {
                    assertThat(item.get("id").asLong()).isEqualTo(tB);
                    assertThat(item.path("peerReadId").asLong()).isZero();
                });

        // b reads msg1 -> a now sees peerReadId >= msg1 (Seen!).
        call(b, "PUT", "messaging/conversations/" + tB + "/read", Map.of("messageId", msg1), 204);
        assertThat(call(a, "GET", "messaging/conversations", null, 200))
                .anySatisfy(item -> {
                    assertThat(item.get("id").asLong()).isEqualTo(tB);
                    assertThat(item.path("peerReadId").asLong()).isEqualTo(msg1);
                });

        // Mark unread / mark read state toggle.
        assertThat(call(b, "PUT", "messaging/conversations/" + tB + "/read-state", Map.of("unread", true), 200).path("markedUnread").asBoolean()).isTrue();
        assertThat(call(b, "PUT", "messaging/conversations/" + tB + "/read-state", Map.of("unread", false), 200).path("markedUnread").asBoolean()).isFalse();

        // Message like / unlike.
        call(b, "PUT", "messaging/messages/" + msg1 + "/like", null, 204);
        call(b, "PUT", "messaging/messages/" + msg1 + "/like", null, 204);
        JsonNode histAfterLike = call(b, "GET", "messaging/conversations/" + tB + "/messages", null, 200);
        assertThat(histAfterLike.get(0).path("likes").asLong()).isEqualTo(1);
        assertThat(histAfterLike.get(0).path("liked").asBoolean()).isTrue();
        call(b, "DELETE", "messaging/messages/" + msg1 + "/like", null, 204);
        assertThat(call(b, "GET", "messaging/conversations/" + tB + "/messages", null, 200).get(0).path("likes").asLong()).isZero();

        // Deleting conversation removes it and prior history ONLY for a; b still sees msg1.
        call(a, "DELETE", "messaging/conversations/" + tB, null, 204);
        assertThat(call(a, "GET", "messaging/conversations", null, 200))
                .noneSatisfy(item -> assertThat(item.get("id").asLong()).isEqualTo(tB));
        assertThat(call(b, "GET", "messaging/conversations/" + tB + "/messages", null, 200)).hasSize(1);

        // When b sends a new message, conversation reappears for a with ONLY the new message (msg1 stays cleared).
        long msg2 = call(b, "POST", "messaging/conversations/" + tB + "/messages", Map.of(
                "clientMessageId", UUID.randomUUID().toString(),
                "body", "Fresh start"
        ), 200).get("id").asLong();
        assertThat(call(a, "GET", "messaging/conversations", null, 200))
                .anySatisfy(item -> assertThat(item.get("id").asLong()).isEqualTo(tB));
        JsonNode aHistoryAfterNew = call(a, "GET", "messaging/conversations/" + tB + "/messages", null, 200);
        assertThat(aHistoryAfterNew).hasSize(1);
        assertThat(aHistoryAfterNew.get(0).get("id").asLong()).isEqualTo(msg2);
    }

    @Test void postEditHistoryTracksRevisionsAndRespectsVisibility() {
        // Connect a and b; leave c unconnected.
        connect();

        // 1. Create published post -> unedited initially.
        Map<String, Object> img1 = Map.of(
                "kind", "IMAGE",
                "url", "/api/social/media/hist-v1.png",
                "fileName", "hist-v1.png",
                "contentType", "image/png",
                "sizeBytes", 1024);
        JsonNode created = call(a, "POST", "social/posts", Map.of(
                "body", "Original draft text v1",
                "visibility", "PUBLIC",
                "commentPolicy", "EVERYONE",
                "attachments", List.of(img1)
        ), 200);
        long postId = created.get("id").asLong();
        assertThat(created.path("editCount").asInt()).isZero();
        assertThat(created.path("editedAt").isNull()).isTrue();

        // 2. No-op edit (identical content) does NOT add a revision or bump editCount.
        JsonNode noOp = call(a, "PUT", "social/posts/" + postId, Map.of(
                "body", "Original draft text v1",
                "visibility", "PUBLIC",
                "commentPolicy", "EVERYONE",
                "attachments", List.of(img1)
        ), 200);
        assertThat(noOp.path("editCount").asInt()).isZero();
        assertThat(noOp.path("editedAt").isNull()).isTrue();
        assertThat(call(a, "GET", "social/posts/" + postId + "/history", null, 200)).hasSize(1);

        // 3. First real edit: update body, commentPolicy, and clear attachments.
        JsonNode edit1 = call(a, "PUT", "social/posts/" + postId, Map.of(
                "body", "Updated body v2",
                "visibility", "PUBLIC",
                "commentPolicy", "CONNECTIONS",
                "attachments", List.of()
        ), 200);
        assertThat(edit1.path("editCount").asInt()).isEqualTo(1);
        assertThat(edit1.path("editedAt").isNull()).isFalse();

        // 4. Second real edit: update body and narrow visibility to CONNECTIONS.
        JsonNode edit2 = call(a, "PUT", "social/posts/" + postId, Map.of(
                "body", "Final body v3",
                "visibility", "CONNECTIONS",
                "commentPolicy", "DISABLED"
        ), 200);
        assertThat(edit2.path("editCount").asInt()).isEqualTo(2);

        // 5. Connected peer b can view complete revision timeline newest -> oldest.
        JsonNode historyForB = call(b, "GET", "social/posts/" + postId + "/history", null, 200);
        assertThat(historyForB).hasSize(3);

        assertThat(historyForB.get(0).path("versionNo").asInt()).isEqualTo(3);
        assertThat(historyForB.get(0).path("current").asBoolean()).isTrue();
        assertThat(historyForB.get(0).path("body").asText()).isEqualTo("Final body v3");
        assertThat(historyForB.get(0).path("visibility").asText()).isEqualTo("CONNECTIONS");
        assertThat(historyForB.get(0).path("commentPolicy").asText()).isEqualTo("DISABLED");
        assertThat(historyForB.get(0).path("attachments")).isEmpty();

        assertThat(historyForB.get(1).path("versionNo").asInt()).isEqualTo(2);
        assertThat(historyForB.get(1).path("current").asBoolean()).isFalse();
        assertThat(historyForB.get(1).path("body").asText()).isEqualTo("Updated body v2");
        assertThat(historyForB.get(1).path("visibility").asText()).isEqualTo("PUBLIC");
        assertThat(historyForB.get(1).path("commentPolicy").asText()).isEqualTo("CONNECTIONS");
        assertThat(historyForB.get(1).path("attachments")).isEmpty();

        assertThat(historyForB.get(2).path("versionNo").asInt()).isEqualTo(1);
        assertThat(historyForB.get(2).path("current").asBoolean()).isFalse();
        assertThat(historyForB.get(2).path("body").asText()).isEqualTo("Original draft text v1");
        assertThat(historyForB.get(2).path("visibility").asText()).isEqualTo("PUBLIC");
        assertThat(historyForB.get(2).path("commentPolicy").asText()).isEqualTo("EVERYONE");
        assertThat(historyForB.get(2).path("attachments")).hasSize(1);
        assertThat(historyForB.get(2).path("attachments").get(0).path("fileName").asText()).isEqualTo("hist-v1.png");

        // 6. Unconnected outsider c cannot inspect CONNECTIONS-only post history (404).
        call(c, "GET", "social/posts/" + postId + "/history", null, 404);

        // 7. Editing an unpublished future-scheduled post does not record public edit history.
        String futureTime = LocalDateTime.now().plusHours(4).withNano(0).toString();
        long schedId = call(a, "POST", "social/posts", Map.of(
                "body", "Future scheduled v1",
                "scheduledAt", futureTime
        ), 200).get("id").asLong();
        JsonNode schedEdited = call(a, "PUT", "social/posts/" + schedId, Map.of(
                "body", "Future scheduled v2"
        ), 200);
        assertThat(schedEdited.path("editCount").asInt()).isZero();
        assertThat(schedEdited.path("editedAt").isNull()).isTrue();
        assertThat(call(a, "GET", "social/posts/" + schedId + "/history", null, 200)).hasSize(1);
    }

    @Test void profileCountsTrackInvitationsConnectionsAndBlocks() {
        long baselineAll = call(a, "GET", "social/profiles/counts", null, 200).path("all").asLong();
        assertThat(baselineAll).isGreaterThanOrEqualTo(2);

        // a invites b, c invites a -> a has outgoing=1, incoming=1, connected=0, blocked=0.
        call(a, "PUT", "social/connections/" + b + "/invite", null, 204);
        call(c, "PUT", "social/connections/" + a + "/invite", null, 204);
        JsonNode midCounts = call(a, "GET", "social/profiles/counts", null, 200);
        assertThat(midCounts.path("all").asLong()).isEqualTo(baselineAll);
        assertThat(midCounts.path("outgoing").asLong()).isEqualTo(1);
        assertThat(midCounts.path("incoming").asLong()).isEqualTo(1);
        assertThat(midCounts.path("connected").asLong()).isZero();
        assertThat(midCounts.path("blocked").asLong()).isZero();

        // b accepts a, a blocks c -> a has connected=1, incoming=0, outgoing=0, blocked=1, all=baselineAll-1.
        call(b, "PUT", "social/connections/" + a + "/accept", null, 204);
        call(a, "PUT", "social/blocks/" + c, null, 204);
        JsonNode blockedCounts = call(a, "GET", "social/profiles/counts", null, 200);
        assertThat(blockedCounts.path("all").asLong()).isEqualTo(baselineAll - 1);
        assertThat(blockedCounts.path("outgoing").asLong()).isZero();
        assertThat(blockedCounts.path("incoming").asLong()).isZero();
        assertThat(blockedCounts.path("connected").asLong()).isEqualTo(1);
        assertThat(blockedCounts.path("blocked").asLong()).isEqualTo(1);

        // a unblocks c -> blocked=0, all restored.
        call(a, "DELETE", "social/blocks/" + c, null, 204);
        JsonNode restoredCounts = call(a, "GET", "social/profiles/counts", null, 200);
        assertThat(restoredCounts.path("all").asLong()).isEqualTo(baselineAll);
        assertThat(restoredCounts.path("blocked").asLong()).isZero();
    }
}
