package com.woopaca.likeknu.service.department;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncement;
import com.woopaca.likeknu.controller.dto.announcement.AnnouncementListResponse;
import com.woopaca.likeknu.controller.dto.base.PageDto;
import com.woopaca.likeknu.controller.dto.department.MyDepartmentResponse;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.job.announcement.department.DepartmentAnnouncementAppender;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.service.AnnouncementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@RecordApplicationEvents
@DataJpaTest
@Import({DepartmentService.class, DepartmentAnnouncementAppender.class, AnnouncementService.class})
class DepartmentServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 2, 10, 0);

    @Autowired
    private DepartmentService departmentService;
    @Autowired
    private DepartmentAnnouncementAppender appender;
    @Autowired
    private AnnouncementService announcementService;
    @Autowired
    private TestEntityManager entityManager;
    @Autowired
    private ApplicationEvents events;

    private Department computer;
    private Department business;
    private Department closed;

    @BeforeEach
    void setUp() {
        computer = saveDepartment("컴퓨터공학과", true);
        business = saveDepartment("경영학과", true);
        closed = saveDepartment("건축학과", false);
        entityManager.persist(Device.builder()
                .id("device").campus(Campus.CHEONAN).registeredAt(NOW).build());
    }

    @Test
    @DisplayName("학과를 고르고 바꾸고 해제하며, 수집하지 않는 학과는 알림을 켤 수 없다")
    void selectsDepartment() {
        assertThat(departmentService.getMyDepartment("device")).isEqualTo(MyDepartmentResponse.NONE);

        departmentService.updateMyDepartment("device", computer.getId(), true);
        flushAndClear();
        assertThat(departmentService.getMyDepartment("device"))
                .satisfies(my -> assertThat(my.department().name()).isEqualTo("컴퓨터공학과"))
                .satisfies(my -> assertThat(my.notification()).isTrue());

        departmentService.updateMyDepartment("device", closed.getId(), true);
        flushAndClear();
        assertThat(departmentService.getMyDepartment("device"))
                .satisfies(my -> assertThat(my.department().name()).isEqualTo("건축학과"))
                .satisfies(my -> assertThat(my.notification()).isFalse());

        departmentService.updateMyDepartment("device", null, true);
        flushAndClear();
        assertThat(departmentService.getMyDepartment("device")).isEqualTo(MyDepartmentResponse.NONE);

        assertThatThrownBy(() -> departmentService.updateMyDepartment("device", 999_999L, false))
                .isInstanceOf(BusinessException.class).hasMessage("학과를 찾을 수 없어요.");
        assertThatThrownBy(() -> departmentService.updateMyDepartment("unknown", computer.getId(), false))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("처음 수집한 글은 저장만 하고, 그 뒤에는 새로 올라온 최근 글만 알린다")
    void notifiesOnlyNewRecentAnnouncements() {
        appender.append(computer.getId(), List.of(item("기존 글", 1, 0)), Map.of(), NOW);
        assertThat(events.stream(NewAnnouncementsSavedEvent.class)).isEmpty();

        appender.append(computer.getId(), List.of(
                item("제목을 고친 글", 1, 0), item("새 글", 2, 0), item("늦게 보인 옛 글", 3, 30)),
                Map.of("https://department/2", "https://department/web/2"), NOW.plusMinutes(30));

        assertThat(events.stream(NewAnnouncementsSavedEvent.class)
                .flatMap(event -> event.announcements().stream()))
                .singleElement()
                .satisfies(saved -> assertThat(saved.getAnnouncementTitle()).isEqualTo("새 글"))
                .satisfies(saved -> assertThat(saved.getAnnouncementUrl()).isEqualTo("https://department/web/2"));
        assertThat(appender.findNewUrls(computer.getId(), List.of(item("새 글", 2, 0), item("다른 글", 4, 0))))
                .containsExactly("https://department/4");
        departmentService.updateMyDepartment("device", computer.getId(), false);
        flushAndClear();
        assertThat(titlesOf(announcementService.getAnnouncements(
                Campus.CHEONAN, Category.DEPARTMENT, PageDto.of(1), "device")))
                .containsExactlyInAnyOrder("제목을 고친 글", "새 글", "늦게 보인 옛 글");
        assertThat(entityManager.find(Department.class, computer.getId()).getLastCollectedAt())
                .isEqualTo(NOW.plusMinutes(30));
    }

    @Test
    @DisplayName("목록과 검색에는 고른 학과의 공지만 나오고, 고르지 않았으면 학과 공지가 나오지 않는다")
    void showsOnlySelectedDepartment() {
        appender.append(computer.getId(), List.of(item("컴공 장학금", 1, 0)), Map.of(), NOW);
        appender.append(business.getId(), List.of(item("경영 장학금", 2, 0)), Map.of(), NOW);
        entityManager.persist(Announcement.builder()
                .announcementTitle("국가 장학금").announcementUrl("https://knu/1").announcementDate(NOW.toLocalDate())
                .campus(Campus.ALL).category(Category.STUDENT_NEWS).tag(Tag.STUDENT_NEWS).build());
        flushAndClear();

        assertThat(announcementService.getAnnouncements(Campus.CHEONAN, Category.DEPARTMENT, PageDto.of(1), "device"))
                .isEmpty();
        assertThat(titlesOf(announcementService.searchAnnouncements(Campus.CHEONAN, PageDto.of(1), "장학금", "device")))
                .containsExactly("국가 장학금");
        assertThat(titlesOf(announcementService.searchAnnouncements(Campus.CHEONAN, PageDto.of(1), "", null)))
                .containsExactly("국가 장학금");

        departmentService.updateMyDepartment("device", computer.getId(), false);
        flushAndClear();

        assertThat(announcementService.getAnnouncements(Campus.CHEONAN, Category.DEPARTMENT, PageDto.of(1), "device"))
                .singleElement()
                .satisfies(announcement -> assertThat(announcement.announcementTag()).isEqualTo("컴퓨터공학과"));
        assertThat(titlesOf(announcementService.searchAnnouncements(Campus.CHEONAN, PageDto.of(1), "장학금", "device")))
                .containsExactlyInAnyOrder("국가 장학금", "컴공 장학금");
        assertThat(titlesOf(announcementService.getAnnouncements(
                Campus.CHEONAN, Category.STUDENT_NEWS, PageDto.of(1), "device")))
                .containsExactly("국가 장학금");
    }

    private static DepartmentAnnouncement item(String title, int id, int daysAgo) {
        LocalDate date = NOW.toLocalDate().minusDays(daysAgo);
        return new DepartmentAnnouncement(title, "https://department/" + id, date);
    }

    private static List<String> titlesOf(List<AnnouncementListResponse> announcements) {
        return announcements.stream().map(AnnouncementListResponse::announcementTitle).toList();
    }

    private Department saveDepartment(String name, boolean collecting) {
        return entityManager.persist(Department.builder()
                .name(name).college("대학").homepageUrl("https://home").collecting(collecting).build());
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
