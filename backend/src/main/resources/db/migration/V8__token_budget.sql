-- Who caused a call of a language model. Empty for calls from before this change, because nobody recorded it.
ALTER TABLE llm_usage_logs ADD COLUMN user_id uuid REFERENCES users (id) ON DELETE SET NULL;
CREATE INDEX idx_llm_usage_user ON llm_usage_logs (user_id, created_at);

-- Background work counts for the person who started it. Empty for older jobs, which count for the owner of the meeting.
ALTER TABLE processing_jobs ADD COLUMN requested_by uuid REFERENCES users (id) ON DELETE SET NULL;
