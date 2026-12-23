CREATE TABLE IF NOT EXISTS website
(
    id            BIGINT                                      NOT NULL AUTO_INCREMENT,
    code          VARCHAR(50)                                 NOT NULL,
    title         VARCHAR(100)                                NOT NULL,
    description   VARCHAR(200)                                NOT NULL,
    url           VARCHAR(300),
    notice        JSON,
    category      ENUM ('ACADEMIC', 'SUPPORT', 'COLLEGE')     NOT NULL,
    campus        ENUM ('ALL', 'SINGWAN', 'CHEONAN', 'YESAN') NOT NULL DEFAULT 'ALL',
    keywords      VARCHAR(300),
    display_order INT                                         NOT NULL DEFAULT 0,
    active        BOOLEAN                                     NOT NULL DEFAULT TRUE,
    created_at    DATETIME                                    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_website_code UNIQUE (code)
);

CREATE INDEX idx_website_active_order ON website (active, display_order);

INSERT INTO website (code, title, description, url, notice, category, campus, keywords, display_order, active)
VALUES ('portal', '포털 (통합정보시스템)', '학적 · 성적 조회 · 등록 · 장학 · 외박 신청', 'https://portal.kongju.ac.kr', NULL, 'ACADEMIC',
        'ALL',
        '포털,통합정보,성적,휴학,복학,등록금,장학,외박', 10, TRUE),
       ('lms', '스마트학습관리시스템 (LMS)', '강의 자료 · 과제 제출 · 온라인 수업', 'https://knulms.kongju.ac.kr', NULL, 'ACADEMIC', 'ALL',
        'lms,이러닝,사이버강의,과제,출석,원격수업', 20, TRUE),
       ('sugang', '수강신청 시스템', '장바구니 · 수강신청 · 개설강좌 조회', 'https://sugang.kongju.ac.kr', NULL, 'ACADEMIC', 'ALL',
        '수강신청,장바구니,강의계획서,시간표', 30, TRUE),
       ('library', '도서관', '도서 검색 · 대출 연장 · 열람실 좌석 예약', 'https://library.kongju.ac.kr', NULL, 'ACADEMIC', 'ALL',
        '도서관,열람실,좌석,대출,논문', 40, TRUE),
       ('main', '국립공주대학교 대표 홈페이지', '학교 안내 · 학사 및 일반 공지사항', 'https://www.kongju.ac.kr', NULL, 'ACADEMIC', 'ALL',
        '공주대,국립공주대,홈페이지,학사공지,학생소식', 50, TRUE),
       ('valueup', '비교과 통합관리시스템 (VALUE UP)', '비교과 프로그램 신청 · 이수 내역 조회', 'https://extra.kongju.ac.kr', NULL, 'SUPPORT',
        'ALL', '밸류업,valueup,비교과,마일리지,장학금', 110, TRUE),
       ('dormitory', '학생생활관 (기숙사)', '모집 공지 · 입퇴사 및 생활 안내', 'https://dormi.kongju.ac.kr', NULL, 'SUPPORT', 'ALL',
        '기숙사,생활관,입사,퇴사,상벌점,드림하우스,비전하우스', 120, TRUE),
       ('job', '진로취업지원실', '채용 정보 · 진로 상담 · 취업 프로그램', 'https://job.kongju.ac.kr', NULL, 'SUPPORT', 'ALL',
        '취업,진로,채용,인턴,현장실습,잡카페', 130, TRUE),
       ('certpia', '증명서 발급 안내', '재학 · 성적 · 졸업증명서 발급 방법 안내', NULL, '{
         "title": "증명서 발급 안내",
         "description": "인터넷 증명발급 사이트는 PC 전용이라 모바일 브라우저에서는 이용할 수 없어요.",
         "items": [
           {
             "label": "모바일 발급 (유료)",
             "detail": "써트피아(Certpia) 앱에서 전자증명서(PDF) 발급"
           },
           {
             "label": "PC 출력 (무료)",
             "detail": "kongju.certpia.com 접속 후 프린터 출력"
           }
         ],
         "campusKiosk": {
           "singwan": "대학본부 2층, 웅비학생회관 1층",
           "cheonan": "제9공학관 1층",
           "yesan": "대학본부(본관) 1층 행정실"
         }
       }', 'SUPPORT', 'ALL', '증명서,재학증명서,성적증명서,졸업증명서,발급,무인발급기,써트피아', 140, TRUE),
       ('webmail', '학생메일 (Office 365)', '@smail.kongju.ac.kr 메일 · Office 365 이용', 'https://outlook.office.com', NULL,
        'SUPPORT', 'ALL', '학생메일,웹메일,메일,smail,오피스,office,아웃룩', 150, TRUE),
       ('college-sabum', '사범대학', '교육계열 학과 안내 및 공지', 'https://sabum.kongju.ac.kr', NULL, 'COLLEGE', 'SINGWAN',
        '사범대,사대,교직,신관', 210, TRUE),
       ('college-insa', '인문사회과학대학', '인문 · 사회 · 경상계열 학과 안내 및 공지', 'https://insa.kongju.ac.kr', NULL, 'COLLEGE',
        'SINGWAN', '인사대,인문사회,경영,경제,행정,신관', 220, TRUE),
       ('college-natural', '자연과학대학', '기초과학계열 학과 안내 및 공지', 'https://natural.kongju.ac.kr', NULL, 'COLLEGE',
        'SINGWAN', '자과대,자연대,자연과학,신관', 230, TRUE),
       ('college-cnh', '간호보건대학', '간호 · 보건 · 의료계열 학과 안내 및 공지', 'https://cnh.kongju.ac.kr', NULL, 'COLLEGE', 'SINGWAN',
        '간호대,간호보건,보건,응급구조,의료정보,신관', 240, TRUE),
       ('college-art', '예술대학', '디자인 · 만화 · 영상 · 무용계열 학과 안내 및 공지', 'https://art.kongju.ac.kr', NULL, 'COLLEGE',
        'SINGWAN', '예대,예술대,게임디자인,가구리빙,만화애니,신관', 250, TRUE),
       ('college-engineering', '공과대학', '공학계열 학부 · 학과 안내 및 공지', 'https://brain.kongju.ac.kr', NULL, 'COLLEGE',
        'CHEONAN', '공대,천안공대,컴퓨터공학,소프트웨어,전기,기계,화학공학,천안', 260, TRUE),
       ('college-industrial', '산업과학대학', '농생명 · 식품 · 동물자원계열 학과 안내 및 공지', 'https://indu.kongju.ac.kr', NULL, 'COLLEGE',
        'YESAN', '산과대,산업과학,식품,동물,원예,산림,예산', 270, TRUE);
