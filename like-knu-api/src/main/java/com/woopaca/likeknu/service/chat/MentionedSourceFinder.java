package com.woopaca.likeknu.service.chat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 답변에서 말한 공지를 찾는다. AI는 제목을 줄이거나 순서를 바꿔 적으므로 두 글자씩 나눠 얼마나 겹치는지로 비교한다.
 */
final class MentionedSourceFinder {

    /** 실제 답변에서 제목을 줄여 쓴 공지는 0.52 이상이었고, 주제만 비슷한 공지는 대부분 0.5보다 낮았다. */
    private static final double MIN_SIMILARITY = 0.5;
    /** 제목을 거의 다 적었으면 재공고처럼 비슷한 공지가 있어도 가장 가까운 공지로 본다. */
    private static final double CLEAR_SIMILARITY = 0.8;
    private static final String SENTENCE_END = "\\n|(?<=[요다]\\.)\\s";

    private final List<Candidate> candidates;
    private final Map<String, Integer> titleCounts = new HashMap<>();

    MentionedSourceFinder(List<ChatSource> sources) {
        candidates = sources.stream()
                .map(source -> new Candidate(source, toComparable(source.title())))
                .filter(candidate -> !candidate.pairs().isEmpty())
                .toList();
        candidates.forEach(candidate -> candidate.pairs().forEach(pair -> titleCounts.merge(pair, 1, Integer::sum)));
    }

    /** 답변에서 말한 순서대로 돌려준다. */
    List<ChatSource> find(String answer) {
        Set<ChatSource> mentioned = new LinkedHashSet<>();
        for (String sentence : answer.split(SENTENCE_END)) {
            mentioned.addAll(findInSentence(toComparable(sentence)));
        }
        return List.copyOf(mentioned);
    }

    /** 이름만 다른 비슷한 공지가 많으므로, 제목이 그대로 없으면 가장 많이 겹치는 공지만 고른다. */
    private List<ChatSource> findInSentence(String sentence) {
        List<ChatSource> exact = candidates.stream()
                .filter(candidate -> sentence.contains(candidate.title()))
                .map(Candidate::source)
                .toList();
        if (!exact.isEmpty()) {
            return exact;
        }
        Set<String> sentencePairs = toPairs(sentence);
        List<ChatSource> closest = new ArrayList<>();
        double highest = MIN_SIMILARITY;
        for (Candidate candidate : candidates) {
            Set<String> matched = new HashSet<>(candidate.pairs());
            matched.retainAll(sentencePairs);
            double similarity = weigh(matched) / weigh(candidate.pairs());
            if (similarity < highest || (similarity < CLEAR_SIMILARITY && isAmbiguous(candidate, matched))) {
                continue;
            }
            if (similarity > highest) {
                closest.clear();
                highest = similarity;
            }
            closest.add(candidate.source());
        }
        return closest;
    }

    /** 겹치는 말이 다른 공지에도 모두 있으면 어느 공지를 말했는지 알 수 없다. 제목이 같은 공지끼리는 함께 고른다. */
    private boolean isAmbiguous(Candidate candidate, Set<String> matched) {
        return candidates.stream().anyMatch(other ->
                !other.title().equals(candidate.title()) && other.pairs().containsAll(matched));
    }

    /** '장학생 모집'처럼 여러 제목에 있는 말은 가볍게, 기관 이름처럼 드문 말은 무겁게 센다. */
    private double weigh(Set<String> pairs) {
        return pairs.stream()
                .sorted()
                .mapToDouble(pair -> Math.log((candidates.size() + 1.0) / titleCounts.get(pair)))
                .sum();
    }

    /** AI가 말머리를 빼거나 기호와 띄어쓰기를 바꿔 적어도 같은 제목으로 본다. 'ㆍ'은 글자로 분류되어 따로 뺀다. */
    private static String toComparable(String text) {
        return text.replaceAll("\\[[^\\]]*]", "").replaceAll("[^\\p{L}\\p{N}]|ㆍ", "");
    }

    private static Set<String> toPairs(String text) {
        Set<String> pairs = new HashSet<>();
        for (int i = 0; i + 2 <= text.length(); i++) {
            pairs.add(text.substring(i, i + 2));
        }
        return pairs;
    }

    private record Candidate(ChatSource source, String title, Set<String> pairs) {

        private Candidate(ChatSource source, String title) {
            this(source, title, toPairs(title));
        }
    }
}
