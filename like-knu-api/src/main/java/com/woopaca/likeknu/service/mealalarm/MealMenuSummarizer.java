package com.woopaca.likeknu.service.mealalarm;

import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 공백으로 구분된 식단에서 알림에 보여줄 대표 메뉴를 고른다.
 */
public final class MealMenuSummarizer {

    private static final int MAX_DISHES = 3;

    /**
     * 정상 식단으로 보는 최소 메뉴 수.
     * 운영하지 않는 날에는 메뉴 대신 '운영없음', '운영 안 함', '휴일' 같은 짧은 문구가 등록되므로 개수로 걸러낸다.
     */
    private static final int MIN_DISHES = 4;

    /** '휴일 운영 안 함'처럼 길어서 개수로 걸러지지 않는 문구. 띄어쓰기를 없앤 뒤 비교한다. */
    private static final Pattern CLOSED_NOTICE = Pattern.compile("운영(없|안|하지|중단)|미운영|미제공|휴무|휴일|휴관|휴업|방학");

    /** 거의 매일 나와서 대표 메뉴로 보여줄 필요가 없는 메뉴 */
    private static final Set<String> COMMON_DISHES = Set.of(
            "밥", "쌀밥", "흰밥", "백미밥", "잡곡밥", "현미밥", "흑미밥", "기장밥", "보리밥",
            "김치", "포기김치", "배추김치", "백김치", "열무김치", "총각김치", "깍두기", "배추겉절이", "겉절이"
    );

    private MealMenuSummarizer() {
    }

    /**
     * @return 메뉴가 {@value #MIN_DISHES}개 미만이거나 운영하지 않는다는 문구면 빈 값
     */
    public static Optional<String> summarize(String menus) {
        if (!StringUtils.hasText(menus)) {
            return Optional.empty();
        }
        List<String> dishes = Arrays.stream(menus.strip().split("\\s+"))
                .distinct()
                .toList();
        if (dishes.size() < MIN_DISHES || CLOSED_NOTICE.matcher(String.join("", dishes)).find()) {
            return Optional.empty();
        }

        List<String> mainDishes = dishes.stream()
                .filter(dish -> !COMMON_DISHES.contains(dish))
                .limit(MAX_DISHES)
                .toList();
        if (mainDishes.isEmpty()) {
            mainDishes = dishes.stream().limit(MAX_DISHES).toList();
        }

        String summary = String.join(", ", mainDishes);
        int remaining = dishes.size() - mainDishes.size();
        return Optional.of(remaining > 0 ? String.format("%s 외 %d개", summary, remaining) : summary);
    }
}
