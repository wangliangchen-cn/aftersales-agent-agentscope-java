package com.example.aftersales;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从 classpath 读取政策文件，并按适用范围筛选当前版本。 */
public final class PolicyRepository {

    private static final Pattern PARAGRAPH_HEADING =
            Pattern.compile("^## ([A-Z][A-Z0-9-]*) (.+)$");
    // 两套演示政策共用解析器，靠 product_scope 隔离适用范围。
    private static final Set<String> CATEGORIES = Set.of(
            "计费", "账号", "故障", "通用",
            "订单与支付", "售后与退款", "系统故障", "通用咨询");
    private final List<PolicyDocument> documents;

    public PolicyRepository() {
        this("classpath*:policies/**/*.md");
    }

    /** 可传入测试资源路径；正常运行仅使用默认的 policies 目录。 */
    public PolicyRepository(String... locationPatterns) {
        var resolver = new PathMatchingResourcePatternResolver();
        List<PolicyDocument> loaded = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        try {
            for (String pattern : locationPatterns) {
                for (Resource resource : resolver.getResources(pattern)) {
                    PolicyDocument document = parse(resource);
                    String key = document.documentId() + "@" + document.version();
                    if (!keys.add(key)) {
                        throw new IllegalStateException("重复的政策文档和版本: " + key);
                    }
                    loaded.add(document);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取政策资源失败", e);
        }
        if (loaded.isEmpty()) {
            throw new IllegalStateException("没有找到政策文件");
        }
        documents = List.copyOf(loaded);
    }

    public List<PolicyDocument> allDocuments() {
        return documents;
    }

    public List<PolicyDocument> findApplicable(
            String tenantId, String productId, String category, LocalDate date) {
        if (tenantId == null || tenantId.isBlank() || productId == null || productId.isBlank()
                || category == null || !CATEGORIES.contains(category) || date == null) {
            throw new IllegalArgumentException("租户、产品、工单类别和查询日期必须有效");
        }

        Map<String, PolicyDocument> latestById = new HashMap<>();
        for (PolicyDocument document : documents) {
            if (document.appliesTo(tenantId, productId, category, date)) {
                latestById.merge(document.documentId(), document,
                        (oldVersion, newVersion) -> compareVersions(oldVersion, newVersion) >= 0
                                ? oldVersion : newVersion);
            }
        }
        return latestById.values().stream()
                .sorted(Comparator.comparing(PolicyDocument::documentId))
                .toList();
    }

    private static int compareVersions(PolicyDocument left, PolicyDocument right) {
        int byDate = left.effectiveFrom().compareTo(right.effectiveFrom());
        if (byDate != 0) {
            return byDate;
        }
        String[] a = left.version().split("\\.");
        String[] b = right.version().split("\\.");
        for (int i = 0; i < 3; i++) {
            int comparison = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (comparison != 0) {
                return comparison;
            }
        }
        return 0;
    }

    private static PolicyDocument parse(Resource resource) throws IOException {
        String source = resource.getDescription();
        String content;
        try (var input = resource.getInputStream()) {
            content = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
            
        }
        if (!content.startsWith("---\n")) {
            throw new IllegalStateException("政策缺少 YAML 元数据: " + source);
        }
        int end = content.indexOf("\n---\n", 4);
        if (end < 0) {
            throw new IllegalStateException("政策元数据没有结束标记: " + source);
        }

        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setCodePointLimit(100_000);
        Object raw = new Yaml(new SafeConstructor(options)).load(content.substring(4, end));
        if (!(raw instanceof Map<?, ?> metadata)) {
            throw new IllegalStateException("政策元数据格式错误: " + source);
        }

        String documentId = requiredString(metadata, "document_id", source);
        String version = requiredString(metadata, "version", source);
        if (!version.matches("\\d+\\.\\d+\\.\\d+")) {
            throw new IllegalStateException("政策版本必须是三段数字: " + source);
        }
        String status = requiredString(metadata, "status", source);
        if (!Set.of("active", "expired").contains(status)) {
            throw new IllegalStateException("未知的政策状态: " + source);
        }
        String category = requiredString(metadata, "category", source);
        if (!CATEGORIES.contains(category)) {
            throw new IllegalStateException("未知的政策类别: " + source);
        }
        LocalDate effectiveFrom = LocalDate.parse(requiredString(metadata, "effective_from", source));
        String endDate = optionalString(metadata, "effective_to", source);
        LocalDate effectiveTo = endDate == null ? null : LocalDate.parse(endDate);
        if (effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) {
            throw new IllegalStateException("政策失效日期早于生效日期: " + source);
        }

        List<PolicyDocument.Paragraph> paragraphs = parseParagraphs(content.substring(end + 5), source);
        return new PolicyDocument(documentId, requiredString(metadata, "title", source), version,
                status, effectiveFrom, effectiveTo,
                requiredStringSet(metadata, "tenant_scope", source),
                requiredStringSet(metadata, "product_scope", source),
                category, paragraphs);
    }

    private static List<PolicyDocument.Paragraph> parseParagraphs(String body, String source) {
        List<PolicyDocument.Paragraph> paragraphs = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        String currentId = null;
        String currentTitle = null;
        StringBuilder currentText = new StringBuilder();
        for (String line : body.split("\n")) {
            Matcher heading = PARAGRAPH_HEADING.matcher(line);
            if (heading.matches()) {
                if (currentId != null) {
                    paragraphs.add(paragraph(currentId, currentTitle, currentText, source));
                }
                currentId = heading.group(1);
                currentTitle = heading.group(2).trim();
                if (!ids.add(currentId)) {
                    throw new IllegalStateException("同一政策内段落 ID 重复: " + source + " #" + currentId);
                }
                currentText = new StringBuilder();
            } else if (currentId != null) {
                currentText.append(line).append('\n');
            }
        }
        if (currentId != null) {
            paragraphs.add(paragraph(currentId, currentTitle, currentText, source));
        }
        if (paragraphs.isEmpty()) {
            throw new IllegalStateException("政策没有带 ID 的段落: " + source);
        }
        return List.copyOf(paragraphs);
    }

    private static PolicyDocument.Paragraph paragraph(
            String id, String title, StringBuilder text, String source) {
        String value = text.toString().trim();
        if (value.isEmpty()) {
            throw new IllegalStateException("政策段落为空: " + source + " #" + id);
        }
        return new PolicyDocument.Paragraph(id, title, value);
    }

    private static String requiredString(Map<?, ?> metadata, String field, String source) {
        Object value = metadata.get(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalStateException("政策字段缺失或格式错误: " + source + " / " + field);
        }
        return text.trim();
    }

    private static String optionalString(Map<?, ?> metadata, String field, String source) {
        Object value = metadata.get(field);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalStateException("政策字段格式错误: " + source + " / " + field);
        }
        return text.trim();
    }

    private static Set<String> requiredStringSet(Map<?, ?> metadata, String field, String source) {
        Object value = metadata.get(field);
        if (!(value instanceof List<?> items) || items.isEmpty()
                || items.stream().anyMatch(item -> !(item instanceof String text) || text.isBlank())) {
            throw new IllegalStateException("政策范围字段格式错误: " + source + " / " + field);
        }
        Set<String> scopes = new HashSet<>();
        for (Object item : items) {
            scopes.add(((String) item).trim());
        }
        return Set.copyOf(scopes);
    }
}
