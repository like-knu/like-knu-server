package com.woopaca.likeknu.admin;

import com.woopaca.likeknu.entity.ReleaseVersion;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ReleaseVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminVersionService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int MAX_LENGTH = 8;
    private static final Pattern VERSION = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){2}");

    private final ReleaseVersionRepository versionRepository;

    /** 앱에 알리는 버전이 맨 앞에 온다. */
    public List<ReleaseVersion> findAll() {
        return versionRepository.findAll(Sort.by(Sort.Direction.DESC, "releaseDate", "id"));
    }

    @Transactional
    public void register(String rawVersion) {
        registerAt(rawVersion, LocalDate.now(SEOUL));
    }

    void registerAt(String rawVersion, LocalDate today) {
        String version = rawVersion == null ? "" : rawVersion.strip();
        if (!VERSION.matcher(version).matches() || version.length() > MAX_LENGTH) {
            throw new BusinessException("버전은 7.0.1처럼 입력해 주세요.");
        }
        ReleaseVersion latest = versionRepository.findLatestVersion();
        if (latest != null && Arrays.compare(parse(version), parse(latest.getVersion())) <= 0) {
            throw new BusinessException("지금 버전(" + latest.getVersion() + ")보다 높은 버전을 입력해 주세요.");
        }
        // 앱에는 날짜가 가장 늦은 버전을 알리므로, 등록된 날짜보다 앞서지 않게 한다.
        LocalDate releaseDate = latest != null && latest.getReleaseDate().isAfter(today) ? latest.getReleaseDate() : today;
        versionRepository.save(new ReleaseVersion(version, releaseDate));
    }

    /** 잘못 등록한 버전을 지우고 바로 앞 버전으로 되돌린다. */
    @Transactional
    public void cancel(Long id) {
        ReleaseVersion latest = versionRepository.findLatestVersion();
        if (latest == null || !latest.getId().equals(id)) {
            throw new BusinessException("가장 최근에 등록한 버전만 취소할 수 있어요.");
        }
        if (versionRepository.count() < 2) {
            throw new BusinessException("버전이 하나는 있어야 해요.");
        }
        versionRepository.delete(latest);
    }

    private static int[] parse(String version) {
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }
}
