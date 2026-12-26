package com.woopaca.likeknu.service;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.WebsiteCategory;
import com.woopaca.likeknu.WebsiteNotice;
import com.woopaca.likeknu.controller.dto.website.WebsiteResponse;
import com.woopaca.likeknu.entity.Website;
import com.woopaca.likeknu.repository.WebsiteRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(WebsiteService.class)
class WebsiteServiceTest {

    @Autowired
    private WebsiteService websiteService;

    @Autowired
    private WebsiteRepository websiteRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("활성화된 사이트만 displayOrder 오름차순으로 반환하고 캠퍼스·키워드·JSON 안내를 매핑한다")
    void getActiveWebsitesReturnsOrderedActiveItems() {
        websiteRepository.save(Website.builder()
                .code("college-engineering")
                .title("공과대학")
                .description("천안캠퍼스")
                .url("https://brain.kongju.ac.kr")
                .category(WebsiteCategory.COLLEGE)
                .campus(Campus.CHEONAN)
                .keywords("공대, 컴퓨터공학, 천안")
                .displayOrder(20)
                .active(true)
                .build());

        websiteRepository.save(Website.builder()
                .code("certpia")
                .title("증명서 발급 안내")
                .description("발급 방법 안내")
                .notice(new WebsiteNotice(
                        "증명서 발급 안내",
                        "안내 설명",
                        List.of(new WebsiteNotice.NoticeItem("모바일", "써트피아 앱")),
                        Map.of("singwan", "대학본부 2층")
                ))
                .category(WebsiteCategory.SUPPORT)
                .campus(Campus.ALL)
                .keywords("증명서,발급")
                .displayOrder(10)
                .active(true)
                .build());

        websiteRepository.save(Website.builder()
                .code("hidden-site")
                .title("숨김 사이트")
                .description("비활성")
                .url("https://www.kongju.ac.kr")
                .category(WebsiteCategory.ACADEMIC)
                .campus(Campus.ALL)
                .displayOrder(1)
                .active(false)
                .build());

        entityManager.flush();
        entityManager.clear();

        List<WebsiteResponse> responses = websiteService.getActiveWebsites();

        assertThat(responses)
                .extracting(WebsiteResponse::id)
                .containsExactly("certpia", "college-engineering");

        WebsiteResponse certpia = responses.get(0);
        assertThat(certpia.campus()).isNull();
        assertThat(certpia.category()).isEqualTo("support");
        assertThat(certpia.keywords()).containsExactly("증명서", "발급");
        assertThat(certpia.notice()).isNotNull();
        assertThat(certpia.notice().items()).containsExactly(new WebsiteNotice.NoticeItem("모바일", "써트피아 앱"));
        assertThat(certpia.notice().campusKiosk()).containsEntry("singwan", "대학본부 2층");

        WebsiteResponse engineering = responses.get(1);
        assertThat(engineering.campus()).isEqualTo("cheonan");
        assertThat(engineering.category()).isEqualTo("college");
        assertThat(engineering.keywords()).containsExactly("공대", "컴퓨터공학", "천안");
    }
}
