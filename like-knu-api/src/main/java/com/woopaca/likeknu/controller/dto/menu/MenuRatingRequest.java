package com.woopaca.likeknu.controller.dto.menu;

/**
 * @param toggle 이미 준 별점과 같은 값을 보냈을 때 취소할지 여부.
 *               값을 보내지 않는 6.5 이하 버전의 앱은 같은 별점을 다시 보내 취소하므로, 없으면 취소로 처리한다.
 */
public record MenuRatingRequest(String deviceId, int rating, Boolean toggle) {

    public boolean isToggle() {
        return toggle == null || toggle;
    }
}
