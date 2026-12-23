CREATE TABLE IF NOT EXISTS lounge_post
(
    id           BIGINT                                      NOT NULL AUTO_INCREMENT,
    device_id    VARCHAR(64)                                 NOT NULL,
    campus       ENUM ('ALL', 'SINGWAN', 'CHEONAN', 'YESAN') NOT NULL,
    nickname     VARCHAR(40)                                 NOT NULL,
    author_token VARCHAR(32)                                 NOT NULL,
    content      VARCHAR(120)                                NOT NULL,
    like_count   INT                                         NOT NULL DEFAULT 0,
    funny_count  INT                                         NOT NULL DEFAULT 0,
    fire_count   INT                                         NOT NULL DEFAULT 0,
    report_count INT                                         NOT NULL DEFAULT 0,
    hidden       BOOLEAN                                     NOT NULL DEFAULT FALSE,
    deleted      BOOLEAN                                     NOT NULL DEFAULT FALSE,
    created_at   DATETIME                                    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX idx_lounge_post_feed ON lounge_post (deleted, hidden, created_at);
CREATE INDEX idx_lounge_post_campus_feed ON lounge_post (campus, deleted, hidden, created_at);
CREATE INDEX idx_lounge_post_device_created ON lounge_post (device_id, created_at);

CREATE TABLE IF NOT EXISTS lounge_reply
(
    id           BIGINT                                      NOT NULL AUTO_INCREMENT,
    post_id      BIGINT                                      NOT NULL,
    device_id    VARCHAR(64)                                 NOT NULL,
    campus       ENUM ('ALL', 'SINGWAN', 'CHEONAN', 'YESAN') NOT NULL,
    nickname     VARCHAR(40)                                 NOT NULL,
    author_token VARCHAR(32)                                 NOT NULL,
    content      VARCHAR(80)                                 NOT NULL,
    report_count INT                                         NOT NULL DEFAULT 0,
    hidden       BOOLEAN                                     NOT NULL DEFAULT FALSE,
    deleted      BOOLEAN                                     NOT NULL DEFAULT FALSE,
    created_at   DATETIME                                    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_lounge_reply_post FOREIGN KEY (post_id) REFERENCES lounge_post (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX idx_lounge_reply_post_visible ON lounge_reply (post_id, deleted, hidden, created_at);
CREATE INDEX idx_lounge_reply_device_created ON lounge_reply (device_id, created_at);

CREATE TABLE IF NOT EXISTS lounge_reaction
(
    id            BIGINT                         NOT NULL AUTO_INCREMENT,
    post_id       BIGINT                         NOT NULL,
    device_id     VARCHAR(64)                    NOT NULL,
    reaction_type ENUM ('LIKE', 'FUNNY', 'FIRE') NOT NULL,
    created_at    DATETIME                       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_reaction_post_device UNIQUE (post_id, device_id),
    CONSTRAINT fk_lounge_reaction_post FOREIGN KEY (post_id) REFERENCES lounge_post (id)
        ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE IF NOT EXISTS lounge_report
(
    id                 BIGINT                 NOT NULL AUTO_INCREMENT,
    target_type        ENUM ('POST', 'REPLY') NOT NULL,
    target_id          BIGINT                 NOT NULL,
    reporter_device_id VARCHAR(64)            NOT NULL,
    reason             VARCHAR(100)           NOT NULL,
    created_at         DATETIME               NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_lounge_report_target_reporter UNIQUE (target_type, target_id, reporter_device_id)
);
