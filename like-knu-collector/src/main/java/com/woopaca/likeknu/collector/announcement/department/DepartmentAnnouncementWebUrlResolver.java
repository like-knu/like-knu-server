package com.woopaca.likeknu.collector.announcement.department;

import com.woopaca.likeknu.collector.announcement.studentnews.StudentNewsURLExtractor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 게시판 목록에 적힌 주소로 열면 본문만 나온다. 웹에서 볼 때처럼 홈페이지 화면으로 열리는 주소를 찾는다.
 */
@Component
@RequiredArgsConstructor
public class DepartmentAnnouncementWebUrlResolver {

    private final StudentNewsURLExtractor urlExtractor;

    /**
     * 같은 게시판의 글은 홈페이지 메뉴 주소가 같으므로 게시판마다 한 번만 요청하고, 나머지는 같은 규칙으로 만든다.
     *
     * @param urls 게시판 목록에 적힌 글 주소
     * @return 글 주소별 홈페이지 화면 주소. 찾지 못하면 글 주소를 그대로 쓴다.
     */
    public Map<String, String> resolve(Collection<String> urls) {
        Map<String, List<String>> urlsByBoard = urls.stream()
                .distinct()
                .collect(Collectors.groupingBy(DepartmentAnnouncementWebUrlResolver::boardOf));
        Map<String, String> webUrls = new HashMap<>();
        for (List<String> boardUrls : urlsByBoard.values()) {
            String first = boardUrls.get(0);
            String firstWebUrl = urlExtractor.extractRedirectURL(first);
            webUrls.put(first, firstWebUrl);

            String menuUrl = firstWebUrl.replaceFirst("\\?.*$", "");
            boolean isPredictable = firstWebUrl.equals(webUrlOf(menuUrl, first));
            for (String url : boardUrls.subList(1, boardUrls.size())) {
                webUrls.put(url, isPredictable ? webUrlOf(menuUrl, url) : urlExtractor.extractRedirectURL(url));
            }
        }
        return webUrls;
    }

    /** https://학과.kongju.ac.kr/bbs/사이트/게시판/글번호/artclView.do에서 글번호 앞까지 */
    private static String boardOf(String url) {
        return url.replaceFirst("/\\d+/artclView\\.do$", "");
    }

    private static String webUrlOf(String menuUrl, String url) {
        String target = "fnct1|@@|" + encode(URI.create(url).getPath() + "?");
        String encoded = Base64.getEncoder().encodeToString(target.getBytes(StandardCharsets.UTF_8));
        return menuUrl + "?enc=" + encode(encoded);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
