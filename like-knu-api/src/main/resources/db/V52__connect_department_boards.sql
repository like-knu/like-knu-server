-- 홈페이지로만 안내하던 학과 가운데 공지 게시판이 있는 29곳을 연결한다. (2026-12-30 확인)
-- 운영 중에 직접 넣은 게시판 주소가 있으면 덮어쓰지 않는다.
-- 뒤의 16곳은 올해 올라온 글이 없지만, 새 글이 올라오면 바로 보이도록 함께 연결한다.
UPDATE department d
    JOIN (
      SELECT '한문교육과' AS name, 'https://hanmoon.kongju.ac.kr/bbs/ZA0120/1133/artclList.do' AS board_url
      UNION ALL SELECT '환경교육과', 'https://envedu.kongju.ac.kr/bbs/ZA0570/1193/artclList.do'
      UNION ALL SELECT '컴퓨터교육과', 'https://comedu.kongju.ac.kr/bbs/ZA0580/1197/artclList.do'
      UNION ALL SELECT '체육교육과', 'https://physical.kongju.ac.kr/bbs/ZA0710/1201/artclList.do'
      UNION ALL SELECT '독어독문학과', 'https://german.kongju.ac.kr/bbs/ZB0230/431/artclList.do'
      UNION ALL SELECT '응용수학과', 'https://apmath.kongju.ac.kr/bbs/ZC0600/1217/artclList.do'
      UNION ALL SELECT '의류상품학과', 'https://fashion.kongju.ac.kr/bbs/ZC0230/1241/artclList.do'
      UNION ALL SELECT '신소재공학부', 'https://ame.kongju.ac.kr/bbs/ZD0400/657/artclList.do'
      UNION ALL SELECT '환경공학과', 'https://evr.kongju.ac.kr/bbs/ZD1310/450/artclList.do'
      UNION ALL SELECT '광공학과', 'https://optical.kongju.ac.kr/bbs/ZD1430/665/artclList.do'
      UNION ALL SELECT '외식상품학과', 'https://fsmn.kongju.ac.kr/bbs/ZE3160/456/artclList.do'
      UNION ALL SELECT '수산생명의학과', 'https://aquamed.kongju.ac.kr/bbs/ZE5110/1249/artclList.do'
      UNION ALL SELECT '영상학과', 'https://knuvis.kongju.ac.kr/bbs/ZG0330/177/artclList.do'
      UNION ALL SELECT '특수교육과', 'https://spedu.kongju.ac.kr/bbs/ZA0380/1154/artclList.do'
      UNION ALL SELECT '유아교육과', 'https://child.kongju.ac.kr/bbs/ZA0400/1171/artclList.do'
      UNION ALL SELECT '물리교육과', 'https://physics.kongju.ac.kr/bbs/ZA9890/1177/artclList.do'
      UNION ALL SELECT '미술교육과', 'https://artedu.kongju.ac.kr/bbs/ZA0740/1210/artclList.do'
      UNION ALL SELECT '행정학과', 'https://public.kongju.ac.kr/bbs/ZB0540/725/artclList.do'
      UNION ALL SELECT '제어계측공학전공', 'https://control.kongju.ac.kr/bbs/ZD1530/417/artclList.do'
      UNION ALL SELECT '전자공학전공', 'https://electron.kongju.ac.kr/bbs/ZD1520/422/artclList.do'
      UNION ALL SELECT '스마트정보기술공학과', 'https://ice.kongju.ac.kr/bbs/ZD0260/302/artclList.do'
      UNION ALL SELECT '스마트인프라공학과', 'https://cee.kongju.ac.kr/bbs/ZD0180/152/artclList.do'
      UNION ALL SELECT '건축학과', 'https://archi.kongju.ac.kr/bbs/ZD1610/444/artclList.do'
      UNION ALL SELECT '그린스마트건축공학과', 'https://archeng.kongju.ac.kr/bbs/ZD1600/442/artclList.do'
      UNION ALL SELECT '부동산학과', 'https://realestate.kongju.ac.kr/bbs/ZE2120/956/artclList.do'
      UNION ALL SELECT '식물자원학과', 'https://pr.kongju.ac.kr/bbs/ZE0820/684/artclList.do'
      UNION ALL SELECT '스마트팜공학과', 'https://smartfe.kongju.ac.kr/bbs/ZE1130/363/artclList.do'
      UNION ALL SELECT '조경학과', 'https://la.kongju.ac.kr/bbs/ZE0880/291/artclList.do'
      UNION ALL SELECT '도자문화융합디자인학과', 'https://ceramicdesign.kongju.ac.kr/bbs/ZG0250/735/artclList.do'
    ) b ON b.name = d.name
SET d.board_url  = b.board_url,
    d.collecting = TRUE
WHERE d.board_url IS NULL;
