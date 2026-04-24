CREATE TABLE study_plan_profile (
    user_id VARCHAR(64) NOT NULL PRIMARY KEY,
    target_school VARCHAR(255) NOT NULL,
    target_major VARCHAR(255) NOT NULL,
    exam_subjects_text TEXT NOT NULL,
    daily_hours INTEGER NOT NULL,
    current_progress TEXT NOT NULL,
    exam_date VARCHAR(32) NOT NULL,
    confirmed_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_plan_profile_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE TABLE study_weekly_plan (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    week_label VARCHAR(64) NOT NULL,
    start_date VARCHAR(32) NOT NULL,
    end_date VARCHAR(32) NOT NULL,
    goal VARCHAR(255) NOT NULL,
    focus TEXT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_weekly_plan_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_study_weekly_plan_user_start ON study_weekly_plan (user_id, start_date ASC, created_at ASC);

ALTER TABLE study_task ADD COLUMN source_type VARCHAR(32) NOT NULL DEFAULT 'manual';
ALTER TABLE study_milestone ADD COLUMN source_type VARCHAR(32) NOT NULL DEFAULT 'manual';
