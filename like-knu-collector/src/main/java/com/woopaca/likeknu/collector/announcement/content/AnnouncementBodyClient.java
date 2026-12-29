package com.woopaca.likeknu.collector.announcement.content;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 공지 원문을 열어 본문을 읽는다. DB에 저장된 주소라도 학교 홈페이지가 아니면 연결하지 않는다.
 */
@Component
public class AnnouncementBodyClient {

    private static final String SCHOOL_DOMAIN = ".kongju.ac.kr";
    private static final String LIBRARY_HOST = "library.kongju.ac.kr";
    /** 학과 홈페이지에서 올린 이미지도 여기에 저장된다. */
    private static final Set<String> IMAGE_HOSTS = Set.of(
            "homepage.kongju.ac.kr", "www.kongju.ac.kr", "kongju.ac.kr");
    private static final Pattern LIBRARY_ARTICLE = Pattern.compile("/bbs/[\\w-]+/(\\w+)$");
    private static final Pattern HOMEPAGE_ARTICLE = Pattern.compile("/bbs/[\\w-]+/\\d+/\\d+/artclView\\.do");

    /** 서버 메모리가 작아 큰 파일은 읽지 않는다. 공지에 붙은 문서는 대부분 1MB가 안 된다. */
    static final int MAX_FILE_SIZE = 10 * 1024 * 1024;

    private final RestClient restClient;
    private final AnnouncementBodyParser parser;

    public AnnouncementBodyClient(@Qualifier("announcementBodyRestClient") RestClient restClient,
                                  AnnouncementBodyParser parser) {
        this.restClient = restClient;
        this.parser = parser;
    }

    /**
     * @return 본문. 학교 홈페이지가 아니거나 본문을 찾지 못하면 비어 있다.
     * @throws AnnouncementDeletedException 학교가 글이 없다고 답했을 때
     */
    public Optional<AnnouncementBody> fetch(String announcementUrl) {
        URI url = URI.create(announcementUrl);
        if (!isSchool(url)) {
            return Optional.empty();
        }
        if (url.getHost().equals(LIBRARY_HOST)) {
            return fetchLibraryArticle(url);
        }
        return parser.parsePage(fetchPage(url));
    }

    /** @return 내려받을 수 있는 첨부파일. 도서관은 이용교육 신청서 정도만 올라와 읽지 않는다. */
    public List<AnnouncementAttachment> fetchAttachments(String announcementUrl) {
        URI url = URI.create(announcementUrl);
        if (!isSchool(url) || url.getHost().equals(LIBRARY_HOST)) {
            return List.of();
        }
        return parser.parseAttachments(fetchPage(url));
    }

    /** @return 본문에 있는 이미지 주소. {@link #downloadImage}로 받는다. */
    public List<String> fetchImages(String announcementUrl) {
        URI url = URI.create(announcementUrl);
        if (!isSchool(url)) {
            return List.of();
        }
        if (url.getHost().equals(LIBRARY_HOST)) {
            return requestLibraryArticle(url).map(parser::parseLibraryImages).orElse(List.of());
        }
        return parser.parseImages(fetchPage(url));
    }

    /**
     * 공지 화면에 적힌 주소라도 그 공지가 있는 홈페이지가 아니면 연결하지 않는다.
     *
     * @return 파일 내용. 너무 크거나, 다른 곳에 있거나, 주소가 잘못됐거나, 학교가 지운 파일이면 비어 있다.
     * @throws RestClientException 연결하지 못했거나 잠시 뒤에 다시 받을 수 있는 오류일 때
     */
    public Optional<byte[]> download(String announcementUrl, AnnouncementAttachment attachment) {
        URI page = URI.create(announcementUrl);
        return resolve(page, attachment.link())
                .filter(file -> isSchool(file) && file.getHost().equals(page.getHost()))
                .flatMap(file -> download(file, false, location -> Optional.empty()));
    }

    /**
     * 이미지는 그 공지가 있는 홈페이지와 학교 대표 홈페이지에서만 받는다.
     *
     * @see #download(String, AnnouncementAttachment)
     */
    public Optional<byte[]> downloadImage(String announcementUrl, String link) {
        URI page = URI.create(announcementUrl);
        // 생활관은 이미지 주소 끝에 '/'를 붙인 주소로 한 번 옮겨 준다.
        return resolveImage(page, page, link)
                .flatMap(image -> download(image, true, location -> resolveImage(page, image, location)));
    }

    private static Optional<URI> resolveImage(URI page, URI base, String link) {
        return resolve(base, link)
                .map(image -> "http".equals(image.getScheme()) && image.getPort() == -1
                        ? URI.create("https" + image.toString().substring("http".length())) : image)
                .filter(image -> "https".equals(image.getScheme()) && image.getHost() != null)
                .filter(image -> image.getHost().equals(page.getHost()) && isSchool(image)
                        || IMAGE_HOSTS.contains(image.getHost()));
    }

    private static Optional<URI> resolve(URI base, String link) {
        try {
            return Optional.of(base.resolve(link.strip().replace(" ", "%20")));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    /** @param onMoved 옮긴 주소를 받아 이어서 받을 주소를 돌려준다. 비어 있으면 받지 못한 것으로 본다. */
    private Optional<byte[]> download(URI file, boolean isImage, Function<String, Optional<URI>> onMoved) {
        return restClient.get()
                .uri(file)
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 404 || status == 410) {
                        return Optional.empty();
                    }
                    String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                    Optional<URI> moved = response.getStatusCode().is3xxRedirection() && location != null
                            ? onMoved.apply(location) : Optional.empty();
                    if (moved.isPresent()) {
                        return download(moved.get(), isImage, next -> Optional.empty());
                    }
                    if (status != 200) {
                        throw new RestClientException("파일 응답 오류. status: " + response.getStatusCode());
                    }
                    MediaType type = response.getHeaders().getContentType();
                    if (isImage && type != null && type.isCompatibleWith(MediaType.TEXT_HTML)) {
                        throw new RestClientException("이미지가 아닌 HTML을 받음");
                    }
                    byte[] content = response.getBody().readNBytes(MAX_FILE_SIZE + 1);
                    return content.length > MAX_FILE_SIZE ? Optional.empty() : Optional.of(content);
                });
    }

    private static boolean isSchool(URI url) {
        return url.getHost() != null && url.getHost().endsWith(SCHOOL_DOMAIN) && "https".equals(url.getScheme());
    }

    private String fetchPage(URI url) {
        return restClient.get()
                .uri(toArticleUrl(url))
                .retrieve()
                .body(String.class);
    }

    /** 도서관 화면은 본문을 나중에 불러오므로 화면이 쓰는 API를 부른다. */
    private Optional<AnnouncementBody> fetchLibraryArticle(URI url) {
        return requestLibraryArticle(url).flatMap(parser::parseLibrary);
    }

    private Optional<JsonNode> requestLibraryArticle(URI url) {
        Matcher article = LIBRARY_ARTICLE.matcher(String.valueOf(url.getFragment()));
        if (!article.find()) {
            return Optional.empty();
        }
        return Optional.ofNullable(restClient.get()
                .uri(URI.create("https://" + LIBRARY_HOST + "/pyxis-api/1/bulletins/1/" + article.group(1)))
                .retrieve()
                .body(JsonNode.class));
    }

    /**
     * 홈페이지 화면 주소(subview.do?enc=...)로 열면 본문이 없다. enc에 들어 있는 글 주소를 꺼내 연다.
     */
    static URI toArticleUrl(URI url) {
        String encoded = UriComponentsBuilder.fromUri(url)
                .build()
                .getQueryParams()
                .getFirst("enc");
        if (encoded == null) {
            return url;
        }
        String base64 = URLDecoder.decode(encoded, StandardCharsets.UTF_8);
        String target = new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        Matcher path = HOMEPAGE_ARTICLE.matcher(URLDecoder.decode(target, StandardCharsets.UTF_8));
        return path.find() ? url.resolve(path.group()) : url;
    }
}
