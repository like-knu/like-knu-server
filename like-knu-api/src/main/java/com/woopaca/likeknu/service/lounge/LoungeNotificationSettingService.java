package com.woopaca.likeknu.service.lounge;

import com.woopaca.likeknu.controller.dto.lounge.LoungeNotificationResponse;
import com.woopaca.likeknu.entity.Device;
import com.woopaca.likeknu.entity.LoungeBlock;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.DeviceRepository;
import com.woopaca.likeknu.repository.LoungeBlockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class LoungeNotificationSettingService {

    private static final int MAX_BLOCKED_AUTHORS = 500;
    private static final Pattern AUTHOR_TOKEN = Pattern.compile("[0-9a-f]{24}");

    private final DeviceRepository deviceRepository;
    private final LoungeBlockRepository loungeBlockRepository;

    public LoungeNotificationResponse getSetting(String deviceId) {
        return new LoungeNotificationResponse(findDevice(deviceId).isLoungeNotification());
    }

    @Transactional
    public LoungeNotificationResponse changeSetting(String deviceId, boolean turnOn) {
        findDevice(deviceId).updateLoungeNotification(turnOn);
        return new LoungeNotificationResponse(turnOn);
    }

    /**
     * 앱에 저장된 차단 목록을 서버에 반영한다. 이미 저장한 작성자는 건너뛰므로 전체 목록을 다시 보내도 된다.
     */
    @Transactional
    public void blockAuthors(String deviceId, List<String> authorTokens) {
        findDevice(deviceId);
        if (authorTokens == null || authorTokens.stream()
                .anyMatch(token -> token == null || !AUTHOR_TOKEN.matcher(token).matches())) {
            throw new BusinessException("차단할 작성자를 확인할 수 없어요.");
        }

        Set<String> blocked = loungeBlockRepository.findAllByDeviceId(deviceId).stream()
                .map(LoungeBlock::getAuthorToken)
                .collect(Collectors.toSet());
        List<LoungeBlock> newBlocks = authorTokens.stream()
                .distinct()
                .filter(token -> !blocked.contains(token))
                .map(token -> new LoungeBlock(deviceId, token))
                .toList();
        if (blocked.size() + newBlocks.size() > MAX_BLOCKED_AUTHORS) {
            throw new BusinessException("차단할 수 있는 인원을 초과했어요.");
        }
        loungeBlockRepository.saveAll(newBlocks);
    }

    private Device findDevice(String deviceId) {
        if (deviceId == null) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
        return deviceRepository.findById(deviceId)
                .orElseThrow(() -> new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요."));
    }
}
