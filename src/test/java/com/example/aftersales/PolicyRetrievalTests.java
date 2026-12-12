package com.example.aftersales;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyRetrievalTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    @Test
    void loadsPublishedPoliciesAndFindsInvoiceParagraph() {
        PolicyRepository repository = new PolicyRepository();
        assertEquals(15, repository.allDocuments().size());
        assertEquals(51, repository.allDocuments().stream()
                .mapToInt(document -> document.paragraphs().size()).sum());

        List<PolicyRetriever.PolicyHit> hits = new PolicyRetriever(repository).search(
                "我想查看上个月的发票", "计费", "tenant-demo", "core-saas", TODAY, 3);
        assertFalse(hits.isEmpty());
        assertEquals("POL-BILLING-INVOICE", hits.get(0).documentId());
        assertEquals("1.0.0", hits.get(0).version());
        assertEquals("INV-001", hits.get(0).paragraphId());
    }

    @Test
    void marketplacePoliciesCoverFiveCategoriesWithoutSaasLeakage() {
        PolicyRepository repository = new PolicyRepository();
        LocalDate date = LocalDate.of(2026, 12, 9);
        assertEquals(7, repository.allDocuments().stream()
                .filter(document -> document.productScope().contains("marketplace")).count());
        for (String category : List.of("订单与支付", "售后与退款", "账号", "系统故障", "通用咨询")) {
            List<PolicyDocument> documents = repository.findApplicable(
                    "tenant-demo", "marketplace", category, date);
            assertFalse(documents.isEmpty(), category);
            assertTrue(documents.stream().allMatch(document ->
                    document.productScope().contains("marketplace")), category);
        }
        assertTrue(repository.findApplicable("tenant-demo", "core-saas", "售后与退款", date).isEmpty());
    }

    @Test
    void marketplaceReturnQuestionFindsReturnParagraph() {
        List<PolicyRetriever.PolicyHit> hits = new PolicyRetriever(new PolicyRepository()).search(
                "我上周买的鞋想退货", "售后与退款", "tenant-demo",
                "marketplace", LocalDate.of(2026, 12, 9), 3);
        assertFalse(hits.isEmpty());
        assertEquals("POL-MARKET-RETURNS", hits.get(0).documentId());
        assertEquals("RET-001", hits.get(0).paragraphId());
    }

    @Test
    void excludesWrongProductDateAndUnrelatedQuestions() {
        PolicyRepository repository = new PolicyRepository();
        assertTrue(repository.findApplicable("tenant-demo", "other-product", "计费", TODAY).isEmpty());
        assertTrue(repository.findApplicable("tenant-demo", "core-saas", "计费",
                LocalDate.of(2026, 11, 30)).isEmpty());
        assertTrue(new PolicyRetriever(repository).search("我上周买的鞋想退货", "计费",
                "tenant-demo", "core-saas", TODAY, 3).isEmpty());
    }

    @Test
    void excludesExpiredVersion() {
        PolicyRepository repository = new PolicyRepository(
                "classpath*:policy-fixtures/expired/*.md");
        assertEquals(1, repository.allDocuments().size());
        assertTrue(repository.findApplicable("tenant-demo", "core-saas", "计费", TODAY).isEmpty());
    }

    @Test
    void keepsTenantSpecificPoliciesSeparate() {
        PolicyRepository repository = new PolicyRepository(
                "classpath*:policy-fixtures/tenant-isolation/*.md");
        List<PolicyDocument> alpha = repository.findApplicable(
                "tenant-alpha", "core-saas", "计费", TODAY);
        List<PolicyDocument> beta = repository.findApplicable(
                "tenant-beta", "core-saas", "计费", TODAY);
        assertEquals(List.of("POL-ALPHA-REFUND"),
                alpha.stream().map(PolicyDocument::documentId).toList());
        assertEquals(List.of("POL-BETA-REFUND"),
                beta.stream().map(PolicyDocument::documentId).toList());
        assertTrue(repository.findApplicable("tenant-demo", "core-saas", "计费", TODAY).isEmpty());
    }
}
