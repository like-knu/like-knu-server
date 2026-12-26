package com.woopaca.likeknu.controller.dto.chat;

import com.woopaca.likeknu.ChatFeedback;

/**
 * @param feedback 평가를 취소하면 null
 */
public record ChatFeedbackRequest(ChatFeedback feedback) {
}
