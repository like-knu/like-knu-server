package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.entity.ChatOpenPercent;
import com.woopaca.likeknu.exception.BusinessException;
import com.woopaca.likeknu.repository.ChatOpenPercentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.CRC32;

/**
 * 챗봇을 일부 기기에만 연다. 비율은 어드민에서 바꾸며, 바꾼 적이 없으면 설정의 값을 쓴다.
 */
@Component
@RequiredArgsConstructor
public class ChatRollout {

    private final ChatOpenPercentRepository openPercentRepository;
    private final ChatProperties properties;

    /** 기기마다 정해진 번호로 고르므로, 비율을 올려도 이미 열린 기기는 계속 열려 있다. */
    boolean isOpenTo(String deviceId) {
        int percent = getPercent();
        if (percent == 100) {
            return true;
        }
        if (!StringUtils.hasText(deviceId)) {
            return false;
        }
        CRC32 hash = new CRC32();
        hash.update(deviceId.getBytes(StandardCharsets.UTF_8));
        return hash.getValue() % 100 < percent || properties.openDevices().contains(deviceId);
    }

    /** 저장해 두지 않고 매번 읽어, 바꾸면 다음 요청부터 바로 적용된다. */
    public int getPercent() {
        return openPercentRepository.findFirstByOrderByIdDesc()
                .map(ChatOpenPercent::getPercent)
                .orElse(properties.openPercent());
    }

    public void changePercent(int percent) {
        if (percent < 0 || percent > 100) {
            throw new BusinessException("비율은 0부터 100까지 입력해 주세요.");
        }
        if (percent != getPercent()) {
            openPercentRepository.save(new ChatOpenPercent(percent, LocalDateTime.now()));
        }
    }

    public List<ChatOpenPercent> findRecentChanges() {
        return openPercentRepository.findTop10ByOrderByIdDesc();
    }

    /** 비율과 관계없이 챗봇을 열도록 설정한 기기의 수 */
    public int countOpenDevices() {
        return properties.openDevices().size();
    }
}
