-- 따로 쓰던 univ_club DB의 동아리 표를 like_knu로 옮긴다.
-- 원래 표는 지우지 않는다. 문제가 없는 것을 확인한 뒤 univ_club DB를 직접 삭제한다.
CREATE TABLE IF NOT EXISTS club
(
    id                     BIGINT        NOT NULL AUTO_INCREMENT,
    name                   VARCHAR(32)   NOT NULL,
    campus                 VARCHAR(8)    NOT NULL,
    category               VARCHAR(32)   NOT NULL,
    tag                    VARCHAR(8)    NOT NULL,
    contact                VARCHAR(128)  NULL,
    instagram              VARCHAR(32)   NULL,
    recruitment_period     VARCHAR(64)   NULL,
    logo_image_url         VARCHAR(256)  NULL,
    introduction           TEXT          NOT NULL,
    introduction_image_url VARCHAR(256)  NULL,
    membership_method      TEXT          NULL,
    recruitment_url        VARCHAR(1024) NULL,
    created_at             TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at             TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    youtube_url            VARCHAR(1024) NULL,
    homepage_url           VARCHAR(1024) NULL,
    PRIMARY KEY (id)
);

INSERT INTO club (id, name, campus, category, tag, contact, instagram, recruitment_period, logo_image_url,
                  introduction, introduction_image_url, membership_method, recruitment_url, created_at, updated_at,
                  youtube_url, homepage_url)
SELECT id, name, campus, category, tag, contact, instagram, recruitment_period, logo_image_url,
       introduction, introduction_image_url, membership_method, recruitment_url, created_at, updated_at,
       youtube_url, homepage_url
FROM univ_club.club;
