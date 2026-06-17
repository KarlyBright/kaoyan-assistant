CREATE TABLE app_user (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    nickname VARCHAR(128) NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL
);

CREATE TABLE chat_session (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_chat_session_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_chat_session_user_updated ON chat_session (user_id, updated_at DESC);

CREATE TABLE chat_message (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    status VARCHAR(16) NOT NULL,
    timestamp BIGINT NOT NULL,
    CONSTRAINT fk_chat_message_session FOREIGN KEY (session_id) REFERENCES chat_session (id),
    CONSTRAINT fk_chat_message_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_chat_message_session_time ON chat_message (session_id, timestamp ASC);

CREATE TABLE study_task (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    completed BOOLEAN NOT NULL,
    date_value VARCHAR(32) NOT NULL,
    duration INTEGER NULL,
    priority VARCHAR(16) NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_task_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_study_task_user_date ON study_task (user_id, date_value ASC, created_at ASC);

CREATE TABLE study_milestone (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    deadline VARCHAR(32) NOT NULL,
    progress INTEGER NOT NULL,
    subtask_total INTEGER NOT NULL,
    subtask_done INTEGER NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_study_milestone_user FOREIGN KEY (user_id) REFERENCES app_user (id)
);

CREATE INDEX idx_study_milestone_user_deadline ON study_milestone (user_id, deadline ASC, created_at ASC);

CREATE TABLE check_in (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id VARCHAR(64) NOT NULL,
    date_value VARCHAR(32) NOT NULL,
    checked BOOLEAN NOT NULL,
    created_at BIGINT NOT NULL,
    updated_at BIGINT NOT NULL,
    CONSTRAINT fk_check_in_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT uk_check_in_user_date UNIQUE (user_id, date_value)
);

CREATE INDEX idx_check_in_user_date ON check_in (user_id, date_value ASC);
