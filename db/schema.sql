-- TalkWiki schema (PostgreSQL 16)
-- 실행: psql -d talkwiki -f db/schema.sql
-- 테이블 9개: users, friendship, chat_room, room_member, import_job,
--            chat_message, wiki_page, page_revision, page_source

DROP TABLE IF EXISTS page_source, page_revision, wiki_page, chat_message,
                     import_job, room_member, chat_room, friendship, users CASCADE;

CREATE EXTENSION IF NOT EXISTS pg_trgm;   -- 메시지 내용 부분 검색(ILIKE '%키워드%')용

-- 1. 사용자
CREATE TABLE users (
    user_id        BIGSERIAL    PRIMARY KEY,
    login_id       VARCHAR(30)  NOT NULL UNIQUE
                   CHECK (login_id ~ '^[a-z0-9_]{4,30}$'),
    password_hash  VARCHAR(100) NOT NULL,            -- BCrypt 해시만 저장
    display_name   VARCHAR(30)  NOT NULL CHECK (length(trim(display_name)) > 0),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 2. 친구 관계: 한 쌍은 한 행만 (작은 id를 user_a_id에)
CREATE TABLE friendship (
    user_a_id      BIGINT       NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    user_b_id      BIGINT       NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    requested_by   BIGINT       NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING'
                   CHECK (status IN ('PENDING', 'ACCEPTED')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    accepted_at    TIMESTAMPTZ  NULL,
    PRIMARY KEY (user_a_id, user_b_id),
    CHECK (user_a_id < user_b_id),
    CHECK (requested_by IN (user_a_id, user_b_id)),
    CHECK ((status = 'ACCEPTED') = (accepted_at IS NOT NULL))
);
CREATE INDEX idx_friendship_user_b ON friendship (user_b_id);

-- 3. 단톡방 (= 위키 하나)
CREATE TABLE chat_room (
    room_id        BIGSERIAL    PRIMARY KEY,
    name           VARCHAR(50)  NOT NULL CHECK (length(trim(name)) > 0),
    invite_code    CHAR(8)      NOT NULL UNIQUE,
    created_by     BIGINT       NOT NULL REFERENCES users(user_id),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 4. 방 멤버: 카톡 닉네임(kakao_name)으로 내보내기 파일의 보낸 사람과 연결
CREATE TABLE room_member (
    member_id      BIGSERIAL    PRIMARY KEY,
    room_id        BIGINT       NOT NULL REFERENCES chat_room(room_id) ON DELETE CASCADE,
    user_id        BIGINT       NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    role           VARCHAR(10)  NOT NULL DEFAULT 'MEMBER'
                   CHECK (role IN ('OWNER', 'MEMBER')),
    kakao_name     VARCHAR(30)  NULL,
    joined_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (room_id, user_id),
    UNIQUE (room_id, kakao_name)          -- NULL은 여러 개 허용
);
CREATE INDEX idx_room_member_user ON room_member (user_id);

-- 5. 대화 가져오기 작업
CREATE TABLE import_job (
    job_id         BIGSERIAL    PRIMARY KEY,
    room_id        BIGINT       NOT NULL REFERENCES chat_room(room_id) ON DELETE CASCADE,
    uploaded_by    BIGINT       NOT NULL REFERENCES users(user_id),
    file_name      VARCHAR(200) NOT NULL,
    file_hash      CHAR(64)     NOT NULL,           -- SHA-256 (같은 파일 중복 방지)
    status         VARCHAR(10)  NOT NULL
                   CHECK (status IN ('RUNNING', 'DONE', 'FAILED')),
    total_lines    INT          NULL CHECK (total_lines >= 0),
    imported_count INT          NULL CHECK (imported_count >= 0),
    error_message  VARCHAR(500) NULL,
    started_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ  NULL,
    UNIQUE (job_id, room_id),                       -- chat_message 복합 FK 대상
    CHECK (status <> 'FAILED' OR error_message IS NOT NULL),
    CHECK (status <> 'DONE'   OR imported_count IS NOT NULL)
);
-- 실패하지 않은 가져오기는 방마다 같은 파일 1번만
CREATE UNIQUE INDEX uq_import_job_room_file
    ON import_job (room_id, file_hash) WHERE status <> 'FAILED';

-- 6. 가져온 카톡 메시지
CREATE TABLE chat_message (
    message_id     BIGSERIAL    PRIMARY KEY,
    room_id        BIGINT       NOT NULL,
    job_id         BIGINT       NOT NULL,
    line_no        INT          NOT NULL CHECK (line_no > 0),
    sent_at        TIMESTAMPTZ  NOT NULL,
    sender_name    VARCHAR(30)  NOT NULL,
    content        TEXT         NOT NULL CHECK (length(content) <= 10000),
    UNIQUE (job_id, line_no),
    -- room_id는 job_id로 알 수 있지만 검색 인덱스를 위해 함께 둠(의도적 반정규화).
    -- 복합 FK로 job의 방과 항상 같도록 강제
    FOREIGN KEY (job_id, room_id) REFERENCES import_job(job_id, room_id) ON DELETE CASCADE
);
CREATE INDEX idx_chat_message_room_sent ON chat_message (room_id, sent_at);
CREATE INDEX idx_chat_message_content_trgm ON chat_message USING gin (content gin_trgm_ops);

-- 7. 위키 문서 (본문은 page_revision에, 여기는 현재 버전 번호만)
CREATE TABLE wiki_page (
    page_id        BIGSERIAL    PRIMARY KEY,
    room_id        BIGINT       NOT NULL REFERENCES chat_room(room_id) ON DELETE CASCADE,
    title          VARCHAR(100) NOT NULL CHECK (length(trim(title)) > 0),
    author_id      BIGINT       NOT NULL REFERENCES users(user_id),
    visibility     VARCHAR(10)  NOT NULL DEFAULT 'ROOM'
                   CHECK (visibility IN ('PRIVATE', 'FRIENDS', 'ROOM')),
    version        INT          NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (room_id, title)
);
CREATE INDEX idx_wiki_page_room ON wiki_page (room_id);

-- 8. 문서 수정 이력 (버전마다 한 행)
CREATE TABLE page_revision (
    revision_id    BIGSERIAL    PRIMARY KEY,
    page_id        BIGINT       NOT NULL REFERENCES wiki_page(page_id) ON DELETE CASCADE,
    version        INT          NOT NULL CHECK (version >= 1),
    content        TEXT         NOT NULL CHECK (length(content) <= 50000),
    editor_id      BIGINT       NOT NULL REFERENCES users(user_id),
    edit_summary   VARCHAR(200) NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (page_id, version)
);

-- 9. 문서의 출처 메시지 (문서 N : 메시지 M)
CREATE TABLE page_source (
    page_id        BIGINT       NOT NULL REFERENCES wiki_page(page_id) ON DELETE CASCADE,
    message_id     BIGINT       NOT NULL REFERENCES chat_message(message_id) ON DELETE CASCADE,
    added_by       BIGINT       NOT NULL REFERENCES users(user_id),
    added_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (page_id, message_id)
);
CREATE INDEX idx_page_source_message ON page_source (message_id);
