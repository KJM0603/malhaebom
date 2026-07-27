-- Initial PostgreSQL schema generated from data/0.9.1v-snapshot.json.
-- Type mappings from the snapshot:
--   DATETIME    -> TIMESTAMP(0)
--   DATETIME(3) -> TIMESTAMP(3)
--   ENUM        -> PostgreSQL enum type
--
-- The snapshot contains an incomplete `banned` entity: `banned_id` has no
-- type and a placeholder field named `Field` has no type. The valid
-- `banned_word` column is retained; banned_id is inferred as BIGINT to match
-- the other entity identifiers, and the placeholder field is omitted.

BEGIN;

CREATE TYPE ai_speech_score AS ENUM (
    '잘함',
    '부분수행',
    '개선필요',
    '판단불가'
);

CREATE TABLE users (
    user_id BIGINT NOT NULL,
    kakao_id BIGINT NOT NULL,
    role VARCHAR(255) NOT NULL DEFAULT 'ROLE_NO_INFO',
    real_name VARCHAR(255),
    email VARCHAR(255) NOT NULL,
    profile_image_id INTEGER,
    refresh_token_hash VARCHAR(255),
    refresh_token_expires_at TIMESTAMP(0),
    CONSTRAINT pk_users PRIMARY KEY (user_id),
    CONSTRAINT uq_users_kakao_id UNIQUE (kakao_id)
);

CREATE TABLE teacher_invite_code (
    code_id BIGINT NOT NULL,
    code VARCHAR(20) NOT NULL,
    school_name VARCHAR(255),
    max_uses INTEGER,
    used_count INTEGER NOT NULL DEFAULT 0,
    issued_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP(0),
    CONSTRAINT pk_teacher_invite_code PRIMARY KEY (code_id),
    CONSTRAINT uq_teacher_invite_code_code UNIQUE (code)
);

CREATE TABLE learning_group (
    group_id BIGINT NOT NULL,
    invite_code VARCHAR(20) NOT NULL,
    group_name VARCHAR(100) NOT NULL,
    group_description VARCHAR(500),
    member_count INTEGER NOT NULL DEFAULT 0,
    owner_user_id BIGINT NOT NULL,
    CONSTRAINT pk_learning_group PRIMARY KEY (group_id),
    CONSTRAINT uq_learning_group_invite_code UNIQUE (invite_code),
    CONSTRAINT fk_learning_group_owner
        FOREIGN KEY (owner_user_id) REFERENCES users (user_id)
);

CREATE TABLE debate_room (
    debate_room_id BIGINT NOT NULL,
    room_name VARCHAR(100) NOT NULL,
    debate_topic VARCHAR(500) NOT NULL,
    debate_type VARCHAR(30) NOT NULL,
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMP(0),
    host_user_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    CONSTRAINT pk_debate_room PRIMARY KEY (debate_room_id),
    CONSTRAINT fk_debate_room_host
        FOREIGN KEY (host_user_id) REFERENCES users (user_id),
    CONSTRAINT fk_debate_room_group
        FOREIGN KEY (group_id) REFERENCES learning_group (group_id)
);

CREATE TABLE group_member (
    user_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    CONSTRAINT pk_group_member PRIMARY KEY (user_id, group_id),
    CONSTRAINT fk_group_member_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT fk_group_member_group
        FOREIGN KEY (group_id) REFERENCES learning_group (group_id)
);

CREATE TABLE debate_room_role (
    debate_room_role_id BIGINT NOT NULL,
    role_number INTEGER NOT NULL,
    position VARCHAR(10) NOT NULL,
    role_name VARCHAR(50),
    speaking_seconds INTEGER NOT NULL DEFAULT 0,
    debate_room_id BIGINT NOT NULL,
    user_id BIGINT,
    CONSTRAINT pk_debate_room_role PRIMARY KEY (debate_room_role_id),
    CONSTRAINT uq_debate_room_role_number UNIQUE (debate_room_id, role_number),
    CONSTRAINT fk_debate_room_role_room
        FOREIGN KEY (debate_room_id) REFERENCES debate_room (debate_room_id),
    CONSTRAINT fk_debate_room_role_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
);

CREATE TABLE debate_transcript (
    transcript_id BIGINT NOT NULL,
    transcript_content TEXT NOT NULL,
    spoken_at TIMESTAMP(3) NOT NULL,
    ended_at TIMESTAMP(3),
    user_id BIGINT NOT NULL,
    debate_room_id BIGINT NOT NULL,
    CONSTRAINT pk_debate_transcript PRIMARY KEY (transcript_id),
    CONSTRAINT fk_debate_transcript_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT fk_debate_transcript_room
        FOREIGN KEY (debate_room_id) REFERENCES debate_room (debate_room_id)
);

CREATE TABLE transcript_ai_report (
    transcript_report_id BIGINT NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    transcript_id BIGINT NOT NULL,
    CONSTRAINT pk_transcript_ai_report PRIMARY KEY (transcript_report_id),
    CONSTRAINT fk_transcript_ai_report_transcript
        FOREIGN KEY (transcript_id) REFERENCES debate_transcript (transcript_id)
);

CREATE TABLE user_ai_report (
    user_report_id BIGINT NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id BIGINT NOT NULL,
    CONSTRAINT pk_user_ai_report PRIMARY KEY (user_report_id),
    CONSTRAINT fk_user_ai_report_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
);

CREATE TABLE ai_report (
    report_id BIGINT NOT NULL,
    report_type VARCHAR(10) NOT NULL,
    feedback_type VARCHAR(10),
    speech_score ai_speech_score,
    side VARCHAR(10),
    content TEXT NOT NULL,
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id BIGINT,
    debate_room_id BIGINT NOT NULL,
    CONSTRAINT pk_ai_report PRIMARY KEY (report_id),
    CONSTRAINT fk_ai_report_user
        FOREIGN KEY (user_id) REFERENCES users (user_id),
    CONSTRAINT fk_ai_report_room
        FOREIGN KEY (debate_room_id) REFERENCES debate_room (debate_room_id)
);

CREATE TABLE help_request_log (
    request_id BIGINT NOT NULL,
    reason VARCHAR(20) NOT NULL,
    etc_text VARCHAR(255),
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    debate_room_id BIGINT NOT NULL,
    requester_user_id BIGINT NOT NULL,
    handled_by_user_id BIGINT,
    CONSTRAINT pk_help_request_log PRIMARY KEY (request_id),
    CONSTRAINT fk_help_request_log_room
        FOREIGN KEY (debate_room_id) REFERENCES debate_room (debate_room_id),
    CONSTRAINT fk_help_request_log_requester
        FOREIGN KEY (requester_user_id) REFERENCES users (user_id),
    CONSTRAINT fk_help_request_log_handler
        FOREIGN KEY (handled_by_user_id) REFERENCES users (user_id)
);

CREATE TABLE notifications (
    notification_id BIGINT NOT NULL,
    type VARCHAR(30) NOT NULL,
    reference_id BIGINT,
    message VARCHAR(255) NOT NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    recipient_user_id BIGINT NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (notification_id),
    CONSTRAINT fk_notifications_recipient
        FOREIGN KEY (recipient_user_id) REFERENCES users (user_id)
);

CREATE TABLE banned (
    banned_id BIGINT NOT NULL,
    banned_word VARCHAR(30),
    CONSTRAINT pk_banned PRIMARY KEY (banned_id)
);

COMMIT;
