package com.woopaca.likeknu.job.announcement.department;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.Category;
import com.woopaca.likeknu.Tag;
import com.woopaca.likeknu.collector.announcement.department.DepartmentAnnouncement;
import com.woopaca.likeknu.entity.Announcement;
import com.woopaca.likeknu.entity.Department;
import com.woopaca.likeknu.job.announcement.event.NewAnnouncementsSavedEvent;
import com.woopaca.likeknu.repository.AnnouncementRepository;
import com.woopaca.likeknu.repository.DepartmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class DepartmentAnnouncementAppender {

    private static final int MAX_TITLE_LENGTH = 70;
    private static final int MAX_URL_LENGTH = 200;
    /** 수집을 오래 쉬었다가 다시 켜도 지난 글이 한꺼번에 알림으로 가지 않게 한다. */
    private static final int NOTIFIABLE_DAYS = 7;

    private final AnnouncementRepository announcementRepository;
    private final DepartmentRepository departmentRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** 아직 저장하지 않은 글의 주소 */
    @Transactional(readOnly = true)
    public List<String> findNewUrls(Long departmentId, List<DepartmentAnnouncement> collected) {
        Set<String> savedUrls = findSaved(departmentId, collected).keySet();
        return collected.stream()
                .map(DepartmentAnnouncement::url)
                .filter(url -> !savedUrls.contains(url))
                .toList();
    }

    /**
     * 처음 보는 글을 저장하고 알린다. 학과를 처음 수집할 때는 이미 있던 글이므로 저장만 한다.
     *
     * @param webUrls 새 글의 주소별 홈페이지 화면 주소
     */
    @Transactional
    public void append(Long departmentId, List<DepartmentAnnouncement> collected, Map<String, String> webUrls,
                       LocalDateTime now) {
        Department department = departmentRepository.findById(departmentId).orElseThrow();
        boolean isFirstCollection = department.getLastCollectedAt() == null;
        LocalDate notifiableFrom = now.toLocalDate().minusDays(NOTIFIABLE_DAYS);

        Map<String, Announcement> savedByUrl = findSaved(departmentId, collected);
        List<Announcement> notifiable = new ArrayList<>();
        for (DepartmentAnnouncement item : collected) {
            String webUrl = webUrls.getOrDefault(item.url(), item.url());
            if (webUrl.length() > MAX_URL_LENGTH) {
                continue;
            }
            String title = item.title().length() > MAX_TITLE_LENGTH
                    ? item.title().substring(0, MAX_TITLE_LENGTH) : item.title();
            Announcement existing = savedByUrl.get(item.url());
            if (existing != null) {
                existing.update(title, existing.getCampus());
                continue;
            }
            Announcement saved = announcementRepository.save(Announcement.builder()
                    .announcementTitle(title)
                    .announcementUrl(webUrl)
                    .simpleUrl(item.url())
                    .announcementDate(item.date())
                    .campus(Campus.ALL)
                    .category(Category.DEPARTMENT)
                    .tag(Tag.ETC)
                    .department(department)
                    .build());
            savedByUrl.put(item.url(), saved);
            if (!isFirstCollection && !item.date().isBefore(notifiableFrom)) {
                notifiable.add(saved);
            }
        }

        department.markCollected(now);
        if (!notifiable.isEmpty()) {
            eventPublisher.publishEvent(new NewAnnouncementsSavedEvent(notifiable));
        }
    }

    private Map<String, Announcement> findSaved(Long departmentId, List<DepartmentAnnouncement> collected) {
        List<String> urls = collected.stream().map(DepartmentAnnouncement::url).toList();
        return announcementRepository.findAllByDepartment_IdAndSimpleUrlIn(departmentId, urls)
                .stream()
                .collect(Collectors.toMap(Announcement::getSimpleUrl, announcement -> announcement, (a, b) -> a));
    }
}
