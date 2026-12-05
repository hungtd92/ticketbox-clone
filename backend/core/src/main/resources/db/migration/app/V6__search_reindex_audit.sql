ALTER TABLE app.audit_logs
    DROP CONSTRAINT audit_logs_action_check,
    DROP CONSTRAINT audit_logs_target_type_check,
    ADD CONSTRAINT audit_logs_action_check CHECK (action IN ('approve', 'reject', 'reindex')),
    ADD CONSTRAINT audit_logs_target_type_check CHECK (target_type IN ('organizer', 'event', 'search'));
