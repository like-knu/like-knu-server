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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class LoungeNotificationSettingService {

    private static final int MAX_BLOCKED_AUTHORS = 500;
    private static final Pattern AUTHOR_TOKEN = Pattern.compile("[0-9a-f]{24}");

    private final DeviceRepository deviceRepository;
    private final LoungeBlockRepository loungeBlockRepository;

    /** 앱을 처음 켜면 기기를 등록하기 전에 조회할 수 있다. 새로 등록한 기기와 같은 값으로 응답한다. */
    public LoungeNotificationResponse getSetting(String deviceId) {
        validateDeviceId(deviceId);
        return new LoungeNotificationResponse(deviceRepository.findById(deviceId)
                .map(Device::isLoungeNotification)
                .orElse(true));
    }

    @Transactional
    public LoungeNotificationResponse changeSetting(String deviceId, boolean turnOn) {
        findDevice(deviceId).updateLoungeNotification(turnOn);
        return new LoungeNotificationResponse(turnOn);
    }

    /**
     * 서버의 차단 목록을 앱에 저장된 목록과 똑같이 맞춘다. 앱에서 차단을 푼 작성자는 지운다.
     */
    @Transactional
    public void replaceBlockedAuthors(String deviceId, List<String> authorTokens) {
        if (authorTokens == null || authorTokens.stream()
                .anyMatch(token -> token == null || !AUTHOR_TOKEN.matcher(token).matches())) {
            throw new BusinessException("차단할 작성자를 확인할 수 없어요.");
        }
        Set<String> requested = new LinkedHashSet<>(authorTokens);
        if (requested.size() > MAX_BLOCKED_AUTHORS) {
            throw new BusinessException("차단할 수 있는 인원을 초과했어요.");
        }

        // 같은 요청이 겹쳐도 중복으로 저장하지 않도록, 저장된 목록을 조회하기 전에 기기를 먼저 잠근다.
        validateDeviceId(deviceId);
        deviceRepository.findByIdForUpdate(deviceId).orElseThrow(this::unknownDevice);

        List<LoungeBlock> saved = loungeBlockRepository.findAllByDeviceId(deviceId);
        loungeBlockRepository.deleteAll(saved.stream()
                .filter(block -> !requested.contains(block.getAuthorToken()))
                .toList());

        saved.stream().map(LoungeBlock::getAuthorToken).forEach(requested::remove);
        loungeBlockRepository.saveAll(requested.stream()
                .map(token -> new LoungeBlock(deviceId, token))
                .toList());
    }

    private Device findDevice(String deviceId) {
        validateDeviceId(deviceId);
        return deviceRepository.findById(deviceId).orElseThrow(this::unknownDevice);
    }

    private void validateDeviceId(String deviceId) {
        if (deviceId == null) {
            throw new BusinessException("기기 정보를 확인할 수 없어요.");
        }
    }

    private BusinessException unknownDevice() {
        return new BusinessException("기기 정보를 확인할 수 없어요. 앱을 다시 실행해 주세요.");
    }
}
