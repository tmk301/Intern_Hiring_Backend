-- Fresh New Reset script for InternHiring PostgreSQL (dev/staging)
-- Preserves: flyway_schema_history, site_configs, category_options, recruiter_form_fields,
--            and the 4 active role-tiered subscription_plans (CANDIDATE_*, PARTNER_*).
-- Note: Also delete corresponding accounts from Supabase Auth (/auth/v1/admin/users)
--       before restarting the Backend so DataInitializer force-seeds the 4 default
--       @intern-hiring.com.vn accounts cleanly.

BEGIN;

TRUNCATE TABLE
    micro_task_snapshots,
    micro_task_submissions,
    job_micro_tasks,
    work_viva_turns,
    work_authenticity_proofs,
    candidate_blind_cvs,
    notifications,
    job_favorites,
    job_change_logs,
    job_applications,
    jobs,
    companies,
    recruiter_applications,
    recruiter_studio_templates,
    user_subscriptions,
    orders,
    processed_webhook_events,
    ai_studio_usage_logs,
    audit_logs
RESTART IDENTITY CASCADE;

DELETE FROM subscription_plans
WHERE code IN ('MEMBER_MONTHLY', 'MEMBER_YEARLY');

TRUNCATE TABLE users RESTART IDENTITY CASCADE;

COMMIT;

VACUUM ANALYZE;
