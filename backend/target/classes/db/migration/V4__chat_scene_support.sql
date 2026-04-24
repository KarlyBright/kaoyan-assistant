ALTER TABLE chat_session ADD COLUMN scene_type VARCHAR(32) NOT NULL DEFAULT 'general';

CREATE INDEX idx_chat_session_user_scene_updated ON chat_session (user_id, scene_type, updated_at DESC);
