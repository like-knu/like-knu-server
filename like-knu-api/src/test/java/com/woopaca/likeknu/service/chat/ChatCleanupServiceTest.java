package com.woopaca.likeknu.service.chat;

import com.woopaca.likeknu.Campus;
import com.woopaca.likeknu.entity.ChatConversation;
import com.woopaca.likeknu.entity.ChatMessage;
import com.woopaca.likeknu.entity.ChatUsage;
import com.woopaca.likeknu.entity.Device;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import(ChatCleanupService.class)
class ChatCleanupServiceTest {

    @Autowired
    private ChatCleanupService cleanupService;
    @Autowired
    private TestEntityManager entityManager;

    @DisplayName("30일이 지난 메시지와 대화를 지우고, 사용량은 기기만 지운다")
    @Test
    void should_deleteExpired() {
        LocalDateTime recent = LocalDateTime.now().minusDays(29);
        LocalDateTime expired = LocalDateTime.now().minusDays(31);
        Device device = entityManager.persist(Device.builder().id("device").campus(Campus.CHEONAN)
                .registeredAt(expired).build());
        ChatConversation expiredConversation = entityManager.persist(new ChatConversation(device, expired));
        entityManager.persist(ChatMessage.question(expiredConversation, "질문", expired));
        ChatConversation continued = entityManager.persist(new ChatConversation(device, expired));
        continued.use(recent);
        ChatMessage expiredMessage = entityManager.persist(ChatMessage.question(continued, "옛 질문", expired));
        ChatMessage recentMessage = entityManager.persist(ChatMessage.question(continued, "질문", recent));
        ChatUsage expiredUsage = entityManager.persist(new ChatUsage(1L, "device", "모델", BigDecimal.ONE, expired));
        ChatUsage recentUsage = entityManager.persist(new ChatUsage(2L, "device", "모델", BigDecimal.ONE, recent));

        cleanupService.deleteExpired();

        assertThat(entityManager.find(ChatConversation.class, expiredConversation.getId())).isNull();
        assertThat(entityManager.find(ChatConversation.class, continued.getId())).isNotNull();
        assertThat(entityManager.find(ChatMessage.class, expiredMessage.getId())).isNull();
        assertThat(entityManager.find(ChatMessage.class, recentMessage.getId())).isNotNull();
        assertThat(entityManager.find(ChatUsage.class, expiredUsage.getId())).satisfies(usage -> {
            assertThat(usage.getDeviceId()).isNull();
            assertThat(usage.getCost()).isEqualByComparingTo("1");
        });
        assertThat(entityManager.find(ChatUsage.class, recentUsage.getId()).getDeviceId()).isEqualTo("device");
    }
}
