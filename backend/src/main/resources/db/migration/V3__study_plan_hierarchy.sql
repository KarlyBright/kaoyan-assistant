CREATE TABLE study_plan (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    version INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL,
    target_school VARCHAR(255) NOT NULL,
    target_major VARCHAR(255) NOT NULL,
    exam_subjects_text TEXT NOT NULL,
    daily_hours INTEGER NOT NULL,
    current_progress TEXT NOT NULL,
    exam_date VARCHAR(32) NOT NULL,
    confirmed_at BIGINT NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_plan_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_study_plan_user_status ON study_plan (user_id, status, created_at DESC);

CREATE TABLE study_plan_phase (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    plan_id VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    start_date VARCHAR(32) NOT NULL,
    end_date VARCHAR(32) NOT NULL,
    goal TEXT NOT NULL,
    completion_criteria TEXT NOT NULL,
    sort_order INTEGER NOT NULL,
    progress INTEGER NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_plan_phase_plan FOREIGN KEY (plan_id) REFERENCES study_plan (id)
);

CREATE INDEX idx_study_plan_phase_plan_sort ON study_plan_phase (plan_id, sort_order ASC, created_at ASC);

ALTER TABLE study_weekly_plan ADD COLUMN plan_id VARCHAR(64);
ALTER TABLE study_weekly_plan ADD COLUMN phase_id VARCHAR(64);
ALTER TABLE study_weekly_plan ADD COLUMN week_index INTEGER NOT NULL DEFAULT 1;
ALTER TABLE study_weekly_plan ADD COLUMN summary TEXT NOT NULL DEFAULT '';
ALTER TABLE study_weekly_plan ADD COLUMN focus_subjects_text TEXT NOT NULL DEFAULT '';
ALTER TABLE study_weekly_plan ADD COLUMN subject_distribution_text TEXT NOT NULL DEFAULT '';
ALTER TABLE study_weekly_plan ADD COLUMN progress INTEGER NOT NULL DEFAULT 0;
ALTER TABLE study_weekly_plan ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'not_started';

ALTER TABLE study_task ADD COLUMN plan_id VARCHAR(64);
ALTER TABLE study_task ADD COLUMN phase_id VARCHAR(64);
ALTER TABLE study_task ADD COLUMN week_id VARCHAR(64);
ALTER TABLE study_task ADD COLUMN subject VARCHAR(64) NOT NULL DEFAULT '';
ALTER TABLE study_task ADD COLUMN task_type VARCHAR(32) NOT NULL DEFAULT 'practice';
ALTER TABLE study_task ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0;

CREATE INDEX idx_study_task_plan_week_date ON study_task (plan_id, week_id, date_value ASC, sort_order ASC, created_at ASC);
