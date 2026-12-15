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
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"admin.password=", "security.rate-limit.enabled=false", "social.enabled=true",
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
    @MockitoBean SupabaseTokenVerificationService tokens;
    @LocalServerPort int port;
    private final ObjectMapper mapper = new ObjectMapper();
    private RestClient http;
    private JdbcTemplate jdbc;
    private long a, b, c;

    @BeforeAll void schema() {
        jdbc = new JdbcTemplate(database);
        new ResourceDatabasePopulator(
                new ClassPathResource("db/migration/V31__professional_network.sql"),
                new ClassPathResource("db/migration/V32__social_moderation_audit_constraints.sql")
        ).execute(database);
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
        when(tokens.verifyToken("user-"+user.getId())).thenReturn(Jwts.claims().subject(user.getSupabaseId().toString()).build());
        return user.getId();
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

    @Test void registeredUsersCanUseNetworkImmediatelyWithoutOptIn() {
        var profile=call(a,"GET","social/profiles/"+b,null,200);
        assertThat(profile.path("name").asText()).isEqualTo("Bao");
        assertThat(profile.has("email") || profile.has("cvList") || profile.has("phoneNumber")).isFalse();
        assertThat(call(a,"GET","social/profiles?search=Bao",null,200))
                .anySatisfy(p -> assertThat(p.get("id").asLong()).isEqualTo(b));
        var post=call(b,"POST","social/posts",Map.of("body","Internship opportunity"),200);
        assertThat(call(c,"GET","social/posts",null,200).get(0).get("id")).isEqualTo(post.get("id"));
        assertThat(call(a,"GET","social/posts?scope=connections",null,200)).isEmpty();
        call(a,"POST","messaging/conversations/"+b,null,403);
        connect();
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
        call(a,"GET","social/posts/"+postId,null,404);

        call(mod,"PUT","social/reports/"+keepReportId+"/dismiss",null,204);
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
        Job openJob = new Job();
        openJob.setTitle("Backend Intern");
        openJob.setCompany("F Foundation");
        openJob.setStatus(JobStatus.APPROVED);
        openJob.setHidden(false);
        openJob.setApplicationDeadline(LocalDate.now().plusDays(14));
        openJob = jobs.save(openJob);

        Job pendingJob = new Job();
        pendingJob.setTitle("Pending Role");
        pendingJob.setStatus(JobStatus.PENDING);
        pendingJob = jobs.save(pendingJob);

        Job expiredJob = new Job();
        expiredJob.setTitle("Expired Role");
        expiredJob.setStatus(JobStatus.APPROVED);
        expiredJob.setApplicationDeadline(LocalDate.now().minusDays(1));
        expiredJob = jobs.save(expiredJob);

        call(a, "POST", "social/posts", Map.of("body", "Cannot share pending", "jobId", pendingJob.getId()), 404);
        call(a, "POST", "social/posts", Map.of("body", "Cannot share expired", "jobId", expiredJob.getId()), 404);

        JsonNode created = call(a, "POST", "social/posts", Map.of("body", "Hiring now!", "jobId", openJob.getId()), 200);
        long postId = created.get("id").asLong();
        assertThat(created.get("sharedJob").asBoolean()).isTrue();
        assertThat(created.get("jobId").asLong()).isEqualTo(openJob.getId());
        assertThat(created.get("jobTitle").asText()).isEqualTo("Backend Intern");

        JsonNode edited = call(a, "PUT", "social/posts/" + postId, Map.of("body", "Updated hiring note"), 200);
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
        call(a, "DELETE", "social/posts/" + postId, null, 204);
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
        Job job = new Job();
        job.setTitle("React TypeScript Intern");
        job.setCompany("MSC Labs");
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
}
