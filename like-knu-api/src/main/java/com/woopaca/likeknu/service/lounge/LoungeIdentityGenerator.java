package com.woopaca.likeknu.service.lounge;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;

public final class LoungeIdentityGenerator {

    private static final String NICKNAME_SALT = "like-knu-lounge-nickname-v1";
    private static final String AUTHOR_SALT = "like-knu-lounge-author-v1";

    private static final String[] ADJECTIVES = {
            "졸린", "배고픈", "신난", "느긋한", "용감한",
            "수줍은", "반짝이는", "따뜻한", "상쾌한", "엉뚱한",
            "다정한", "차분한", "설레는", "씩씩한", "호기심많은",
            "행복한", "부지런한", "심심한", "기분좋은", "평화로운"
    };

    private static final String[] NOUNS = {
            "수달", "다람쥐", "펭귄", "고양이", "강아지",
            "토끼", "햄스터", "여우", "판다", "쿼카",
            "알파카", "고슴도치", "오리", "참새", "돌고래",
            "코알라", "너구리", "북극곰", "병아리", "물범"
    };

    private LoungeIdentityGenerator() {
    }

    public static String generateNickname(String deviceId, LocalDate date) {
        byte[] digest = sha256(NICKNAME_SALT + ":" + date + ":" + deviceId);
        int adjectiveIndex = Byte.toUnsignedInt(digest[0]) % ADJECTIVES.length;
        int nounIndex = Byte.toUnsignedInt(digest[1]) % NOUNS.length;
        int number = ((Byte.toUnsignedInt(digest[2]) << 8 | Byte.toUnsignedInt(digest[3])) % 99) + 1;
        return String.format("%s %s %02d", ADJECTIVES[adjectiveIndex], NOUNS[nounIndex], number);
    }

    public static String generateAuthorToken(String deviceId) {
        byte[] digest = sha256(AUTHOR_SALT + ":" + deviceId);
        return HexFormat.of().formatHex(digest, 0, 12);
    }

    private static byte[] sha256(String value) {
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
            return messageDigest.digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 algorithm not available", exception);
        }
    }
}
