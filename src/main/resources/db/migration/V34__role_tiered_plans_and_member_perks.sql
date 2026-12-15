-- Role-tiered subscription plans (Candidate "Hoi vien" & Enterprise "Doi tac"),
-- Mock Viva practice flag, AI Studio usage logs, and saved Recruiter Studio templates.

-- 1. Add target_role to subscription_plans, allow SEMI_ANNUAL billing cycle, and migrate active plans
ALTER TABLE subscription_plans
    ADD COLUMN IF NOT EXISTS target_role VARCHAR(20) NOT NULL DEFAULT 'CANDIDATE';

ALTER TABLE subscription_plans
    DROP CONSTRAINT IF EXISTS subscription_plans_billing_cycle_check;

ALTER TABLE subscription_plans
    ADD CONSTRAINT subscription_plans_billing_cycle_check
    CHECK (billing_cycle IN ('MONTHLY', 'SEMI_ANNUAL', 'YEARLY'));

UPDATE subscription_plans
SET is_active = FALSE, updated_at = CURRENT_TIMESTAMP
WHERE code IN ('MEMBER_MONTHLY', 'MEMBER_YEARLY');

INSERT INTO subscription_plans (code, name, description, price, billing_cycle, duration_days, target_role, is_active, created_at, updated_at)
VALUES
    ('CANDIDATE_MONTHLY', 'Gói Hội viên Tháng', 'Gói 30 ngày cho Ứng viên/Thực tập sinh: 10 CV, không giới hạn Verified Work Proof, Mock Viva luyện tập thử và AI Fit Check theo từng tin tuyển dụng.', 30000, 'MONTHLY', 30, 'CANDIDATE', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('CANDIDATE_6M', 'Gói Hội viên 6 Tháng (Mua 5 tặng 1)', 'Gói 180 ngày tiết kiệm 17% (mua 5 tặng 1) đồng hành trọn mùa tìm thực tập cùng đầy đủ đặc quyền AI & Blind Passport.', 150000, 'SEMI_ANNUAL', 180, 'CANDIDATE', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('PARTNER_6M', 'Gói Đối tác Doanh nghiệp 6 Tháng', 'Gói 180 ngày cho Doanh nghiệp: đăng tin không giới hạn, AI Co-Pilot & AI Micro-Task không giới hạn, so sánh ứng viên song song và kho mẫu Rubric.', 1490000, 'SEMI_ANNUAL', 180, 'RECRUITER', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('PARTNER_YEARLY', 'Gói Đối tác Doanh nghiệp Năm', 'Gói 365 ngày tiết kiệm 16% cho Doanh nghiệp tuyển dụng dài hạn quanh năm với đầy đủ bộ công cụ Hiring Studio & Blind Cockpit.', 2490000, 'YEARLY', 365, 'RECRUITER', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT (code) DO UPDATE SET
    name = EXCLUDED.name,
    description = EXCLUDED.description,
    price = EXCLUDED.price,
    billing_cycle = EXCLUDED.billing_cycle,
    duration_days = EXCLUDED.duration_days,
    target_role = EXCLUDED.target_role,
    is_active = TRUE,
    updated_at = CURRENT_TIMESTAMP;

-- 2. Mock Viva practice flag on work_authenticity_proofs
ALTER TABLE work_authenticity_proofs
    ADD COLUMN IF NOT EXISTS is_practice BOOLEAN NOT NULL DEFAULT FALSE;

-- 3. AI Studio usage tracking table (Free recruiter 30-day quota)
CREATE TABLE IF NOT EXISTS ai_studio_usage_logs (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action_type VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ai_studio_usage_user_created
    ON ai_studio_usage_logs (user_id, created_at);

-- 4. Saved Recruiter Studio JD & Rubric templates (Partner perk)
CREATE TABLE IF NOT EXISTS recruiter_studio_templates (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    template_name VARCHAR(120) NOT NULL,
    job_type VARCHAR(40),
    work_mode VARCHAR(40),
    blind_screening_mode VARCHAR(32) NOT NULL DEFAULT 'BLIND_CV_WITH_VIVA',
    sla_days INTEGER NOT NULL DEFAULT 5,
    evaluation_focus_tags_json TEXT,
    description_markdown TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_recruiter_studio_tpl_user
    ON recruiter_studio_templates (user_id, created_at DESC);
