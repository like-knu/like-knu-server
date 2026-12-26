package com.woopaca.likeknu.service.chat;

import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * 답변에서 말한 장소, 학교 사이트, 동아리를 찾는다. 이름이 짧고 AI가 그대로 적으므로 이름이 있는지만 본다.
 */
final class NamedSourceFinder {

    private static final int MIN_NAME_LENGTH = 2;
    /** '동선'처럼 짧은 이름은 '동 선택'과 맞지 않도록 띄어 쓴 말에서 찾지 않는다. */
    private static final int MAX_SHORT_NAME_LENGTH = 3;

    private final Map<String, List<ChatSource>> sourcesByName = new TreeMap<>(
            Comparator.comparing(String::length).reversed().thenComparing(Comparator.naturalOrder()));

    NamedSourceFinder(Collection<NamedSource> candidates) {
        candidates.forEach(candidate -> toNames(candidate.name()).forEach(name -> sourcesByName.merge(
                name, List.of(candidate.source()),
                (a, b) -> Stream.concat(a.stream(), b.stream()).distinct().toList())));
    }

    /** 답변에서 말한 순서대로 돌려준다. */
    List<ChatSource> find(String answer) {
        AnswerText text = new AnswerText(answer);
        Map<ChatSource, Integer> positions = new LinkedHashMap<>();
        // '문화체육관'을 '체육관'으로도 보지 않도록 긴 이름부터 찾고, 찾은 자리는 지운다.
        for (Map.Entry<String, List<ChatSource>> entry : sourcesByName.entrySet()) {
            int position = text.take(entry.getKey());
            if (position >= 0) {
                entry.getValue().forEach(source -> positions.merge(source, position, Math::min));
            }
        }
        return positions.entrySet()
                .stream()
                .sorted(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .toList();
    }

    /** '포털 (통합정보시스템)'은 둘 중 하나만 말해도 찾는다. */
    private static List<String> toNames(String name) {
        return Stream.concat(Stream.of(name), Stream.of(name.split("[():]")))
                .map(NamedSourceFinder::normalize)
                .filter(part -> part.length() >= MIN_NAME_LENGTH)
                .distinct()
                .toList();
    }

    static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]|ㆍ", "");
    }

    /** 글자와 숫자만 남긴 답변. '올라온'에서 '라온'을 찾지 않도록 낱말이 시작하는 자리를 기억한다. */
    private static final class AnswerText {

        private final StringBuilder letters = new StringBuilder();
        private final BitSet wordStarts = new BitSet();
        private final BitSet afterSpaces = new BitSet();

        private AnswerText(String answer) {
            boolean isSeparated = true;
            boolean isAfterSpace = false;
            for (char letter : answer.toLowerCase(Locale.ROOT).toCharArray()) {
                if (normalize(String.valueOf(letter)).isEmpty()) {
                    isSeparated = true;
                    isAfterSpace |= Character.isWhitespace(letter);
                    continue;
                }
                wordStarts.set(letters.length(), isSeparated);
                afterSpaces.set(letters.length(), isAfterSpace);
                letters.append(letter);
                isSeparated = false;
                isAfterSpace = false;
            }
        }

        /** 이름이 처음 나온 자리를 돌려주고, 나온 자리를 모두 지운다. 없으면 -1이다. */
        private int take(String name) {
            int first = -1;
            for (int start = letters.indexOf(name); start >= 0; start = letters.indexOf(name, start + 1)) {
                int end = start + name.length();
                if (!isName(start, end)) {
                    continue;
                }
                first = first < 0 ? start : first;
                letters.replace(start, end, " ".repeat(name.length()));
            }
            return first;
        }

        private boolean isName(int start, int end) {
            if (!wordStarts.get(start)) {
                return false;
            }
            int nextSpace = afterSpaces.nextSetBit(start + 1);
            boolean isSpaced = nextSpace >= 0 && nextSpace < end;
            // 'IF'를 'IFRS'에서 찾지 않는다. 한글 조사는 이름에 붙여 쓰므로 그대로 둔다.
            boolean isPartOfWord = end < letters.length() && !wordStarts.get(end)
                    && isLatin(letters.charAt(end - 1)) && isLatin(letters.charAt(end));
            return !isPartOfWord && !(isSpaced && end - start <= MAX_SHORT_NAME_LENGTH);
        }

        private static boolean isLatin(char letter) {
            return letter < 128 && Character.isLetterOrDigit(letter);
        }
    }

    record NamedSource(String name, ChatSource source) {
    }
}
