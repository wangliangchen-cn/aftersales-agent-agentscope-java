package com.example.aftersales;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 在已通过租户和版本筛选的段落中做轻量关键词检索。 */
public final class PolicyRetriever {

    private static final Pattern TERM_PATTERN =
            Pattern.compile("([\\p{IsHan}]+)|([a-z]+)|([0-9]+)");

    private final PolicyRepository repository;

    public PolicyRetriever(PolicyRepository repository) {
        this.repository = repository;
    }

    public record PolicyHit(String documentId, String documentTitle, String version,
                            String paragraphId, String paragraphTitle, String text, int score) {
        public String citationId() {
            return documentId + "@" + version + "#" + paragraphId;
        }
    }

    public List<PolicyHit> search(String question, String category, String tenantId,
                                  String productId, LocalDate date, int limit) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("检索问题不能为空");
        }
        if (limit < 1 || limit > 20) {
            throw new IllegalArgumentException("检索条数必须在 1 到 20 之间");
        }
        Set<String> queryTerms = terms(question);
        if (queryTerms.isEmpty()) {
            return List.of();
        }

        List<PolicyHit> hits = new ArrayList<>();
        for (PolicyDocument document : repository.findApplicable(tenantId, productId, category, date)) {
            for (PolicyDocument.Paragraph paragraph : document.paragraphs()) {
                int score = 5 * overlap(queryTerms, terms(paragraph.title()))
                        + overlap(queryTerms, terms(paragraph.text()));
                if (score > 0) {
                    hits.add(new PolicyHit(document.documentId(), document.title(),
                            document.version(), paragraph.id(), paragraph.title(),
                            paragraph.text(), score));
                }
            }
        }
        return hits.stream()
                .sorted(Comparator.comparingInt(PolicyHit::score).reversed()
                        .thenComparing(PolicyHit::documentId)
                        .thenComparing(PolicyHit::paragraphId))
                .limit(limit)
                .toList();
    }

    private static int overlap(Set<String> query, Set<String> paragraph) {
        int count = 0;
        for (String term : query) {
            if (paragraph.contains(term)) {
                count++;
            }
        }
        return count;
    }

    private static Set<String> terms(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);
        Matcher matcher = TERM_PATTERN.matcher(normalized);
        Set<String> result = new HashSet<>();
        while (matcher.find()) {
            String chinese = matcher.group(1);
            if (chinese != null) {
                if (chinese.length() == 1) {
                    result.add(chinese);
                } else {
                    for (int i = 0; i < chinese.length() - 1; i++) {
                        result.add(chinese.substring(i, i + 2));
                    }
                }
            } else {
                result.add(matcher.group());
            }
        }
        return result;
    }
}
