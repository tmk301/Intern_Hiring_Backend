ALTER TABLE public.audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_check;

ALTER TABLE public.audit_logs ADD CONSTRAINT audit_logs_action_check
    CHECK (action IN (
        'USER_ROLE_UPDATED',
        'USER_RESTRICTION_UPDATED',
        'USER_DELETED',
        'ADMIN_JOB_CREATED',
        'ADMIN_JOB_UPDATED',
        'ADMIN_JOB_TRASHED',
        'ADMIN_JOB_RESTORED',
        'ADMIN_JOB_DELETED',
        'JOB_APPROVED',
        'JOB_REJECTED',
        'CATEGORY_CREATED',
        'CATEGORY_UPDATED',
        'CATEGORY_DELETED',
        'RECRUITER_APPLICATION_APPROVED',
        'RECRUITER_APPLICATION_REJECTED',
        'RECRUITER_FORM_FIELD_CREATED',
        'RECRUITER_FORM_FIELD_UPDATED',
        'RECRUITER_FORM_FIELD_DELETED',
        'SOCIAL_REPORT_HIDDEN',
        'SOCIAL_REPORT_DISMISSED'
    ));

ALTER TABLE public.audit_logs DROP CONSTRAINT IF EXISTS audit_logs_target_type_check;

ALTER TABLE public.audit_logs ADD CONSTRAINT audit_logs_target_type_check
    CHECK (target_type IN (
        'USER',
        'JOB',
        'CATEGORY_OPTION',
        'RECRUITER_APPLICATION',
        'RECRUITER_FORM_FIELD',
        'SOCIAL_REPORT'
    ));
