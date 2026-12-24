package com.woopaca.likeknu.service.traystacking;

import com.woopaca.likeknu.admin.AdminLinks;
import com.woopaca.likeknu.entity.TrayStackingNicknameReport;
import com.woopaca.likeknu.entity.TrayStackingPlayer;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.external.slack.SlackChannels;
import com.woopaca.likeknu.external.slack.SlackClient;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.TrayStackingNicknameReportRepository;
import com.woopaca.likeknu.repository.TrayStackingPlayerRepository;
import com.woopaca.likeknu.service.lounge.LoungeContentValidator;
import com.woopaca.likeknu.service.lounge.LoungeIdentityGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 순위에 보이는 닉네임. 처음에는 자동으로 정하고, 참가자가 하루에 한 번 바꿀 수 있다.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class TrayStackingNicknameService {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int MIN_LENGTH = 2;
    private static final int MAX_LENGTH = 10;
    private static final int MAX_GENERATE_ATTEMPTS = 10;
    private static final Pattern WHITESPACES = Pattern.compile("\\s+");
    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("[가-힣a-zA-Z0-9 ]+");
    /** 앱을 운영하는 사람으로 보일 수 있는 이름 */
    private static final List<String> RESERVED_WORDS = List.of("운영자", "운영진", "관리자", "공주대처럼", "admin");

    private final DeviceRepository deviceRepository;
    private final TrayStackingPlayerRepository playerRepository;
    private final TrayStackingNicknameReportRepository reportRepository;
    private final LoungeContentValidator contentValidator;
    private final SlackClient slackClient;
    private final AdminLinks adminLinks;

    /** 앱에서 '다시 뽑기'를 누르면 보여줄 닉네임 */
    public String generateRandom() {
        return generate(UUID.randomUUID().toString());
    }

    String generate(String seed) {
        String nickname = "";
        for (int attempt = 0; attempt < MAX_GENERATE_ATTEMPTS; attempt++) {
            nickname = LoungeIdentityGenerator.generateGameNickname(seed, attempt);
            if (!playerRepository.existsByNickname(nickname)) {
                return nickname;
            }
        }
        return nickname;
    }

    @Transactional
    public void change(String deviceId, String nickname) {
        changeAt(deviceId, nickname, LocalDateTime.now(SEOUL));
    }

    void changeAt(String deviceId, String rawNickname, LocalDateTime now) {
        String nickname = normalizeAndValidate(rawNickname);
        TrayStackingPlayer player = playerRepository.findByIdForUpdate(deviceId == null ? "" : deviceId)
                .orElseThrow(() -> new BusinessException("게임을 먼저 한 판 해야 닉네임을 정할 수 있어요."));
        if (player.getNickname().equals(nickname)) {
            return;
        }
        if (!player.canChangeNicknameOn(now.toLocalDate())) {
            throw new BusinessException("닉네임은 하루에 한 번만 바꿀 수 있어요.");
        }
        // DB는 대소문자를 구분하지 않으므로, 내 닉네임의 대소문자만 바꿀 때는 중복으로 보지 않는다.
        if (!player.getNickname().equalsIgnoreCase(nickname) && playerRepository.existsByNickname(nickname)) {
            throw new BusinessException("다른 사람이 쓰고 있는 닉네임이에요.");
        }
        // 이미 신고한 사람은 같은 닉네임을 다시 신고할 수 없으므로, 신고가 쌓여 초기화된 닉네임은 다시 쓰지 못하게 한다.
        if (reportRepository.existsByDeviceIdAndNicknameAndNicknameBlockedTrue(deviceId, nickname)) {
            throw new BusinessException("신고가 쌓여 더 이상 쓸 수 없는 닉네임이에요.");
        }
        int reportCount = reportRepository.countByDeviceIdAndNicknameAndHandledFalse(deviceId, nickname);
        player.changeNickname(nickname, reportCount, now);
        try {
            playerRepository.saveAndFlush(player);
        } catch (DataIntegrityViolationException exception) {
            // 확인한 뒤에 다른 사람이 같은 닉네임을 먼저 저장한 경우
            throw new BusinessException("다른 사람이 쓰고 있는 닉네임이에요.");
        }
    }

    @Transactional
    public void report(String reporterDeviceId, String nickname) {
        reportAt(reporterDeviceId, nickname, LocalDateTime.now(SEOUL));
    }

    void reportAt(String reporterDeviceId, String nickname, LocalDateTime now) {
        // 잠근 뒤에 중복을 확인해야 동시에 들어온 신고를 놓치거나 두 번 세지 않는다.
        TrayStackingPlayer player = playerRepository.findByNicknameForUpdate(nickname == null ? "" : nickname)
                .orElseThrow(() -> new BusinessException("이미 바뀐 닉네임이에요."));
        if (!StringUtils.hasText(reporterDeviceId) || !deviceRepository.existsById(reporterDeviceId)) {
            throw new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
        }
        if (player.getDeviceId().equals(reporterDeviceId)) {
            throw new BusinessException("내 닉네임은 신고할 수 없어요.");
        }
        if (LoungeIdentityGenerator.isGeneratedNickname(player.getNickname())) {
            throw new BusinessException("자동으로 정해진 닉네임은 신고할 수 없어요.");
        }
        if (reportRepository.existsByDeviceIdAndNicknameAndReporterDeviceId(
                player.getDeviceId(), player.getNickname(), reporterDeviceId)) {
            throw new BusinessException("이미 신고한 닉네임이에요.");
        }

        String reportedNickname = player.getNickname();
        reportRepository.save(new TrayStackingNicknameReport(
                player.getDeviceId(), reportedNickname, reporterDeviceId, now));
        int reportCount = player.registerNicknameReport();
        boolean isReset = reportCount >= TrayStackingPlayer.NICKNAME_RESET_REPORT_THRESHOLD;
        if (isReset) {
            player.changeNickname(generate(player.getDeviceId()), 0, now);
            reportRepository.findAllByDeviceIdAndNickname(player.getDeviceId(), reportedNickname)
                    .forEach(TrayStackingNicknameReport::blockNickname);
        }

        slackClient.sendMessageAsync(String.format(
                "🚨 *식판 쌓기 닉네임 신고 접수*\n• 닉네임: %s\n• 누적 신고: %d회%s\n%s",
                reportedNickname, reportCount, isReset ? " *(5회 누적, 자동 닉네임으로 변경됨)*" : "",
                adminLinks.reports()
        ), SlackChannels.REPORT);
    }

    private String normalizeAndValidate(String rawNickname) {
        String nickname = rawNickname == null
                ? ""
                : WHITESPACES.matcher(Normalizer.normalize(rawNickname, Normalizer.Form.NFC).strip()).replaceAll(" ");
        if (LoungeIdentityGenerator.isGeneratedNickname(nickname)) {
            return nickname;
        }
        if (nickname.length() < MIN_LENGTH || nickname.length() > MAX_LENGTH) {
            throw new BusinessException(String.format("닉네임은 %d~%d자로 정해주세요.", MIN_LENGTH, MAX_LENGTH));
        }
        if (!ALLOWED_CHARACTERS.matcher(nickname).matches()) {
            throw new BusinessException("닉네임에는 한글, 영문, 숫자만 쓸 수 있어요.");
        }
        String compact = nickname.replace(" ", "").toLowerCase(Locale.ROOT);
        if (RESERVED_WORDS.stream().anyMatch(compact::contains)) {
            throw new BusinessException("운영자로 오해할 수 있는 닉네임은 쓸 수 없어요.");
        }
        return contentValidator.normalizeAndValidate(nickname, MAX_LENGTH);
    }

    /** 어드민에서 닉네임을 초기화한다. 신고받은 뒤에 이미 다른 닉네임으로 바꿨으면 다시 쓰지 못하게만 한다. */
    @Transactional
    public void resetByAdmin(Long reportId) {
        resetByAdminAt(reportId, LocalDateTime.now(SEOUL));
    }

    void resetByAdminAt(Long reportId, LocalDateTime now) {
        TrayStackingNicknameReport report = findReport(reportId);
        playerRepository.findByIdForUpdate(report.getDeviceId())
                .filter(player -> player.getNickname().equalsIgnoreCase(report.getNickname()))
                .ifPresent(player -> player.changeNickname(generate(player.getDeviceId()), 0, now));
        reportRepository.findAllByDeviceIdAndNickname(report.getDeviceId(), report.getNickname())
                .forEach(it -> {
                    it.blockNickname();
                    it.markHandled();
                });
    }

    /** 처리한 신고는 더 세지 않는다. 이미 다시 쓰지 못하게 된 닉네임은 그대로 막아 둔다. */
    @Transactional
    public void dismissByAdmin(Long reportId) {
        TrayStackingNicknameReport report = findReport(reportId);
        playerRepository.findByIdForUpdate(report.getDeviceId())
                .filter(player -> player.getNickname().equalsIgnoreCase(report.getNickname()))
                .ifPresent(TrayStackingPlayer::clearNicknameReports);
        reportRepository.findAllByDeviceIdAndNickname(report.getDeviceId(), report.getNickname())
                .forEach(TrayStackingNicknameReport::markHandled);
    }

    private TrayStackingNicknameReport findReport(Long reportId) {
        return reportRepository.findById(reportId)
                .orElseThrow(() -> new BusinessException("신고를 찾을 수 없어요."));
    }
}
