package com.example.aftersales;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** 一份政策及其可单独引用的段落。 */
public record PolicyDocument(
        String documentId,
        String title,
        String version,
        String status,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        Set<String> tenantScope,
        Set<String> productScope,
        String category,
        List<Paragraph> paragraphs) {

    public record Paragraph(String id, String title, String text) {
    }

    public boolean appliesTo(String tenantId, String productId, String ticketCategory, LocalDate date) {
        return "active".equals(status)
                && category.equals(ticketCategory)
                && !date.isBefore(effectiveFrom)
                && (effectiveTo == null || !date.isAfter(effectiveTo))
                && (tenantScope.contains("*") || tenantScope.contains(tenantId))
                && (productScope.contains("*") || productScope.contains(productId));
    }
}
