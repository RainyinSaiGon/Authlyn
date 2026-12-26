-- Users read the newest events about their own account.
CREATE INDEX IF NOT EXISTS idx_audit_logs_target_user_id_created_at ON audit_logs (target_user_id, created_at DESC);
