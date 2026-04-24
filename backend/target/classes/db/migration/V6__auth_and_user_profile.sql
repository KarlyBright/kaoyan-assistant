ALTER TABLE app_user ADD COLUMN username VARCHAR(64) NULL;
ALTER TABLE app_user ADD COLUMN password_hash VARCHAR(255) NULL;
ALTER TABLE app_user ADD COLUMN avatar VARCHAR(255) NULL;
ALTER TABLE app_user ADD COLUMN signature VARCHAR(255) NULL;
ALTER TABLE app_user ADD COLUMN status VARCHAR(32) NULL;
ALTER TABLE app_user ADD COLUMN target_school VARCHAR(255) NULL;
ALTER TABLE app_user ADD COLUMN target_major VARCHAR(255) NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_app_user_username ON app_user(username);

CREATE TABLE auth_session (
    token VARCHAR(128) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    created_at BIGINT NOT NULL,
    expires_at BIGINT NOT NULL,
    PRIMARY KEY (token)
);

CREATE INDEX IF NOT EXISTS idx_auth_session_user_id ON auth_session(user_id);
