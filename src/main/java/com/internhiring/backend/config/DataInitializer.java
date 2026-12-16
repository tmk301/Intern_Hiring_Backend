package com.internhiring.backend.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internhiring.backend.entity.Company;
import com.internhiring.backend.entity.Order;
import com.internhiring.backend.entity.OrderStatus;
import com.internhiring.backend.entity.Role;
import com.internhiring.backend.entity.SubscriptionPlan;
import com.internhiring.backend.entity.SubscriptionStatus;
import com.internhiring.backend.entity.User;
import com.internhiring.backend.entity.UserSubscription;
import com.internhiring.backend.repository.CompanyRepository;
import com.internhiring.backend.repository.OrderRepository;
import com.internhiring.backend.repository.SubscriptionPlanRepository;
import com.internhiring.backend.repository.UserRepository;
import com.internhiring.backend.repository.UserSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final String LEGACY_ADMIN_EMAIL = "admin@intern-hiring.com";
    private static final String DEFAULT_ADMIN_EMAIL = "admin@intern-hiring.com.vn";
    private static final String SEED_PARTNER_PLAN_CODE = "PARTNER_YEARLY";
    private static final String SEED_PARTNER_ORDER_CODE = "ORD-SEED-PARTNER-YEARLY";

    @Value("${seed.enabled:true}")
    private boolean seedEnabled;

    @Value("${seed.admin-email:${admin.email:admin@intern-hiring.com.vn}}")
    private String adminEmail;

    @Value("${seed.moderator-email:moderator@intern-hiring.com.vn}")
    private String moderatorEmail;

    @Value("${seed.candidate-email:candidate@intern-hiring.com.vn}")
    private String candidateEmail;

    @Value("${seed.recruiter-email:recruiter@intern-hiring.com.vn}")
    private String recruiterEmail;

    @Value("${seed.default-password:${admin.password:}}")
    private String defaultPassword;

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final OrderRepository orderRepository;
    private final UserSubscriptionRepository userSubscriptionRepository;
    private final SupabaseConfig supabaseConfig;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    private record SeedAccountSpec(
            String email,
            Role role,
            String firstName,
            String lastName,
            String phoneNumber
    ) {}

    @Override
    public void run(String... args) {
        if (!seedEnabled) {
            log.debug(">>> Default account seeding disabled.");
            return;
        }
        if (defaultPassword == null || defaultPassword.isBlank()) {
            log.warn(">>> SEED_DEFAULT_PASSWORD / ADMIN_PASSWORD is not configured; skipping default account seeding.");
            return;
        }

        String normalizedAdminEmail = normalizeAdminEmail(adminEmail);
        List<SeedAccountSpec> specs = List.of(
                new SeedAccountSpec(normalizedAdminEmail, Role.ADMIN, "System", "Admin", "0900000001"),
                new SeedAccountSpec(moderatorEmail, Role.MODERATOR, "System", "Moderator", "0900000002"),
                new SeedAccountSpec(candidateEmail, Role.CANDIDATE, "Minh Khôi", "Nguyễn", "0900000003"),
                new SeedAccountSpec(recruiterEmail, Role.RECRUITER, "Lan Anh", "Trần", "0900000004")
        );

        for (SeedAccountSpec spec : specs) {
            if (spec.email() == null || spec.email().isBlank()) {
                continue;
            }
            try {
                User user = ensureSeededAccount(spec);
                if (user != null && spec.role() == Role.RECRUITER) {
                    ensureSeededRecruiterPartnerSubscription(user);
                    ensureSeededRecruiterCompany(user);
                }
            } catch (Exception e) {
                log.warn(">>> Failed to seed default account {} ({}): {}", spec.email(), spec.role(), e.getMessage());
            }
        }
    }

    private String normalizeAdminEmail(String email) {
        if (email == null || email.isBlank() || LEGACY_ADMIN_EMAIL.equalsIgnoreCase(email.trim())) {
            return DEFAULT_ADMIN_EMAIL;
        }
        return email.trim();
    }

    private User ensureSeededAccount(SeedAccountSpec spec) {
        Optional<User> existingOpt = userRepository.findByEmail(spec.email());
        if (existingOpt.isPresent()) {
            User existing = existingOpt.get();
            boolean changed = false;
            if (existing.getSupabaseId() == null) {
                UUID supabaseId = createOrFetchSupabaseUser(spec);
                existing.setSupabaseId(supabaseId);
                changed = true;
            }
            if (existing.getRole() != spec.role()) {
                existing.setRole(spec.role());
                changed = true;
            }
            if (changed) {
                existing = userRepository.save(existing);
                log.info(">>> Linked/updated default seeded account: {} ({})", spec.email(), spec.role());
            } else {
                log.info(">>> Default seeded account already exists: {} ({})", spec.email(), spec.role());
            }
            return existing;
        }

        UUID supabaseId = createOrFetchSupabaseUser(spec);
        User created = new User();
        created.setEmail(spec.email());
        created.setSupabaseId(supabaseId);
        created.setFirstName(spec.firstName());
        created.setLastName(spec.lastName());
        created.setPhoneNumber(spec.phoneNumber());
        created.setRole(spec.role());
        User saved = userRepository.save(created);
        log.info(">>> Created default seeded account: {} ({})", spec.email(), spec.role());
        return saved;
    }

    private void ensureSeededRecruiterPartnerSubscription(User recruiter) {
        Optional<SubscriptionPlan> planOpt = subscriptionPlanRepository.findByCode(SEED_PARTNER_PLAN_CODE);
        if (planOpt.isEmpty()) {
            log.warn(">>> Partner plan {} not found; skipping seeded partner subscription for {}", SEED_PARTNER_PLAN_CODE, recruiter.getEmail());
            return;
        }
        SubscriptionPlan plan = planOpt.get();
        LocalDateTime now = LocalDateTime.now();

        Optional<UserSubscription> activeSub = userSubscriptionRepository
                .findTopByUserIdAndStatusOrderByEndDateDesc(recruiter.getId(), SubscriptionStatus.ACTIVE)
                .filter(sub -> sub.getEndDate() != null && sub.getEndDate().isAfter(now));

        LocalDateTime expireAt;
        if (activeSub.isPresent()) {
            expireAt = activeSub.get().getEndDate();
        } else {
            Order order = orderRepository.findByOrderCode(SEED_PARTNER_ORDER_CODE).orElseGet(() -> {
                Order newOrder = Order.builder()
                        .orderCode(SEED_PARTNER_ORDER_CODE)
                        .user(recruiter)
                        .plan(plan)
                        .amount(plan.getPrice())
                        .currency("VND")
                        .status(OrderStatus.COMPLETED)
                        .paymentMethod("SYSTEM_SEED")
                        .transactionId("SEED-PARTNER-001")
                        .completedAt(now)
                        .note("Gói Đối tác mặc định cho tài khoản mẫu")
                        .build();
                return orderRepository.save(newOrder);
            });

            expireAt = now.plusDays(plan.getDurationDays());
            UserSubscription subscription = UserSubscription.builder()
                    .user(recruiter)
                    .plan(plan)
                    .order(order)
                    .startDate(now)
                    .endDate(expireAt)
                    .status(SubscriptionStatus.ACTIVE)
                    .autoRenew(false)
                    .build();
            userSubscriptionRepository.save(subscription);
            log.info(">>> Seeded active {} subscription for {}", SEED_PARTNER_PLAN_CODE, recruiter.getEmail());
        }

        if (!recruiter.isMember() || recruiter.getMemberExpireAt() == null || recruiter.getMemberExpireAt().isBefore(expireAt)) {
            recruiter.setMember(true);
            recruiter.setMemberExpireAt(expireAt);
            userRepository.save(recruiter);
        }
    }

    private void ensureSeededRecruiterCompany(User recruiter) {
        if (companyRepository.findByRecruiterId(recruiter.getId()).isPresent()) {
            return;
        }

        String taxCode = companyRepository.existsByTaxCodeIgnoreCaseAndRecruiterIdNot("0318889999", recruiter.getId())
                ? "0318889998"
                : "0318889999";

        Company company = new Company();
        company.setRecruiter(recruiter);
        company.setRecruiterApplication(null);
        company.setCompanyFullName("Công ty Cổ phần Công nghệ InternHiring Việt Nam");
        company.setCompanyDisplayName("InternHiring Tech VN");
        company.setTaxCode(taxCode);
        company.setBillingAddress("Tầng 12, Bitexco Financial Tower, Số 2 Hải Triều, Phường Bến Nghé, Quận 1, Thành phố Hồ Chí Minh");
        company.setCompanySize("2 - 10 - 50 nhân sự");
        company.setCompanyPhone("02838889999");
        company.setCompanyWebsite("https://intern-hiring.com.vn");
        company.setCompanyIntro(
                "Đối tác doanh nghiệp mẫu trên nền tảng InternHiring — tiên phong quy trình tuyển dụng thực tập sinh công bằng với Blind CV, AI Viva và cam kết phản hồi SLA 100%.");
        company.setLogoUrl("https://placehold.co/256x256/2463EB/FFFFFF.png?text=IH");
        company.setCoverUrl("https://placehold.co/1200x400/0F3EA3/FFFFFF.png?text=InternHiring+Tech+VN");
        company.setAddresses(
                "[{\"headOffice\":\"Trụ sở chính TP.HCM\",\"provinceCode\":\"79\",\"province\":\"Thành phố Hồ Chí Minh\",\"districtCode\":\"760\",\"district\":\"Quận 1\",\"detail\":\"Số 2 Hải Triều, Phường Bến Nghé\",\"isDefault\":true}]");
        company.setGalleryUrls("[]");
        companyRepository.save(company);
        log.info(">>> Seeded default company profile '{}' for {}", company.getCompanyDisplayName(), recruiter.getEmail());
    }

    private UUID createOrFetchSupabaseUser(SeedAccountSpec spec) {
        String url = supabaseConfig.getProjectUrl() + "/auth/v1/admin/users";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", "Bearer " + supabaseConfig.getServiceRoleKey());
        headers.set("apikey", supabaseConfig.getAnonKey());

        Map<String, Object> body = Map.of(
                "email", spec.email(),
                "password", defaultPassword,
                "email_confirm", true,
                "user_metadata", Map.of(
                        "first_name", spec.firstName(),
                        "last_name", spec.lastName()
                )
        );

        try {
            HttpEntity<Map<String, Object>> request = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, request, String.class);

            JsonNode node = objectMapper.readTree(response.getBody());
            return UUID.fromString(node.get("id").asText());
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 422) {
                log.info(">>> Seeded user {} already exists on Supabase Auth, fetching supabase_id...", spec.email());
                return fetchSupabaseUserId(spec.email());
            }
            throw new RuntimeException("Supabase Admin API error for " + spec.email() + ": " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            throw new RuntimeException("Failed to create user " + spec.email() + " on Supabase: " + e.getMessage(), e);
        }
    }

    private UUID fetchSupabaseUserId(String email) {
        String url = supabaseConfig.getProjectUrl() + "/auth/v1/admin/users?page=1&per_page=1000";

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + supabaseConfig.getServiceRoleKey());
        headers.set("apikey", supabaseConfig.getAnonKey());

        try {
            HttpEntity<Void> request = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, request, String.class);

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode users = root.has("users") ? root.get("users") : root;

            if (users.isArray()) {
                for (JsonNode userNode : users) {
                    if (email.equalsIgnoreCase(userNode.path("email").asText())) {
                        return UUID.fromString(userNode.get("id").asText());
                    }
                }
            }
            throw new RuntimeException("User not found on Supabase Auth after 422: " + email);
        } catch (Exception e) {
            throw new RuntimeException("Failed to fetch user " + email + " from Supabase: " + e.getMessage(), e);
        }
    }
}
