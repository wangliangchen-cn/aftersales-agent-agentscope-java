package com.example.aftersales;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AftersalesWorkflowTests {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 4);
    private final PolicyRetriever retriever = new PolicyRetriever(new PolicyRepository());

    @Test
    void offTopicQuestionDoesNotReachPolicySearchOrHumanHandoff() {
        AtomicBoolean answererCalled = new AtomicBoolean();
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> new TicketClassifier.Classification("范围外", null,
                        List.of(), "询问天气"), retriever,
                (question, hits) -> {
                    answererCalled.set(true);
                    return null;
                });

        AftersalesWorkflow.Result result = workflow.handle(
                "你好啊，今天天气怎么样", "tenant-demo", "marketplace", DATE);

        assertEquals("范围外", result.status());
        assertNull(result.category());
        assertEquals(AftersalesWorkflow.OUT_OF_SCOPE_REPLY, result.answer());
        assertEquals(List.of(), result.citations());
        assertEquals(false, answererCalled.get());
    }

    @Test
    void returnsAnswerWithVerifiedParagraph() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("计费"), retriever,
                (question, hits) -> new PolicyAnswerAgent.AnswerDraft(
                        "账单管理员可在账单与发票页面查看。",
                        List.of("POL-BILLING-INVOICE@1.0.0#INV-001"), false, ""));

        AftersalesWorkflow.Result result = workflow.handle(
                "我想查看上个月的发票", "tenant-demo", "core-saas", DATE);
        assertEquals("已回答", result.status());
        assertEquals("计费", result.category());
        assertEquals("INV-001", result.citations().get(0).paragraphId());
    }

    @Test
    void fabricatedCitationCannotBecomeAnswered() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("计费"), retriever,
                (question, hits) -> new PolicyAnswerAgent.AnswerDraft(
                        "这是一条没有依据的结论。",
                        List.of("POL-BILLING-INVOICE@9.9.9#INV-999"), false, ""));

        AftersalesWorkflow.Result result = workflow.handle(
                "我想查看上个月的发票", "tenant-demo", "core-saas", DATE);
        assertEquals("转人工", result.status());
        assertNull(result.answer());
        assertEquals(List.of(), result.citations());
    }

    @Test
    void answerWithoutCitationIsTransferred() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("计费"), retriever,
                (question, hits) -> new PolicyAnswerAgent.AnswerDraft(
                        "请查看发票页面。", List.of(), false, ""));

        AftersalesWorkflow.Result result = workflow.handle(
                "我想查看上个月的发票", "tenant-demo", "core-saas", DATE);
        assertEquals("转人工", result.status());
        assertNull(result.answer());
    }

    @Test
    void modelFailureIsNotReportedAsAnswered() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("计费"), retriever,
                (question, hits) -> {
                    throw new IllegalStateException("模型暂时不可用");
                });

        AftersalesWorkflow.Result result = workflow.handle(
                "我想查看上个月的发票", "tenant-demo", "core-saas", DATE);
        assertEquals("处理失败", result.status());
        assertNull(result.answer());
    }

    @Test
    void noPolicySkipsAnswerModel() {
        AtomicBoolean called = new AtomicBoolean();
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("计费"), retriever,
                (question, hits) -> {
                    called.set(true);
                    return null;
                });

        AftersalesWorkflow.Result result = workflow.handle(
                "我上周买的鞋想退货", "tenant-demo", "core-saas", DATE);
        assertEquals("转人工", result.status());
        assertEquals(false, called.get());
    }

    @Test
    void marketplaceAnswerCitesMarketplacePolicy() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("售后与退款"), retriever,
                (question, hits) -> new PolicyAnswerAgent.AnswerDraft(
                        "请提供本人订单号、商品和退货原因，具体资格需要核对。",
                        List.of("POL-MARKET-RETURNS@1.0.0#RET-001"), false, ""));

        AftersalesWorkflow.Result result = workflow.handle(
                "我上周买的鞋想退货", "tenant-demo", "marketplace", DATE);
        assertEquals("已回答", result.status());
        assertEquals("售后与退款", result.category());
        assertEquals("POL-MARKET-RETURNS", result.citations().get(0).documentId());
        assertEquals("RET-001", result.citations().get(0).paragraphId());
    }

    @Test
    void refundQuestionsTransferBeforePolicyAnswer() {
        for (String question : List.of("我要申请退款", "取消订单后钱没到账", "退货后能退多少钱")) {
            AtomicBoolean answerCalled = new AtomicBoolean();
            AftersalesWorkflow workflow = new AftersalesWorkflow(
                    ignored -> classified("售后与退款"), retriever,
                    (ignored, hits) -> {
                        answerCalled.set(true);
                        return null;
                    });
            AftersalesWorkflow.Result result = workflow.handle(
                    question, "tenant-demo", "marketplace", DATE);
            assertEquals("转人工", result.status());
            assertEquals("售后与退款", result.category());
            assertNull(result.answer());
            assertEquals(false, answerCalled.get());
        }
    }

    @Test
    void refundButtonErrorKeepsSystemIncidentPath() {
        AtomicBoolean answerCalled = new AtomicBoolean();
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                ignored -> classified("系统故障"), retriever,
                (ignored, hits) -> {
                    answerCalled.set(true);
                    return new PolicyAnswerAgent.AnswerDraft(
                            "请记录页面错误并由人工核对是否已创建申请。",
                            List.of("POL-MARKET-INCIDENT@1.0.0#SYS-003"), false, "");
                });
        AftersalesWorkflow.Result result = workflow.handle(
                "退款按钮点击后页面报错", "tenant-demo", "marketplace", DATE);
        assertEquals("已回答", result.status());
        assertEquals("系统故障", result.category());
        assertEquals(true, answerCalled.get());
    }

    @Test
    void personalizedAnswerCitesPolicyAndAuthorizedTransaction() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("售后与退款"), retriever,
                (question, hits, transactions) -> new PolicyAnswerAgent.AnswerDraft(
                        "这笔交易记录显示购买了商品；是否符合退货条件还需核对签收和商品状态。",
                        List.of("POL-MARKET-RETURNS@1.0.0#RET-001"),
                        List.of("TXN-0001"), false, ""), List.of(transaction()));

        AftersalesWorkflow.Result result = workflow.handle(
                "这笔商品想退货", "tenant-demo", "marketplace", DATE);
        assertEquals("已回答", result.status());
        assertEquals("RET-001", result.citations().get(0).paragraphId());
        assertEquals("TXN-0001", result.transactionCitations().get(0).transactionId());
    }

    @Test
    void fabricatedOrMissingTransactionCitationCannotBecomeAnswered() {
        for (List<String> citedIds : List.of(List.of("TXN-9999"), List.<String>of())) {
            AftersalesWorkflow workflow = new AftersalesWorkflow(
                    question -> classified("售后与退款"), retriever,
                    (question, hits, transactions) -> new PolicyAnswerAgent.AnswerDraft(
                            "这是某笔交易的结论。",
                            List.of("POL-MARKET-RETURNS@1.0.0#RET-001"),
                            citedIds, false, ""), List.of(transaction()));
            AftersalesWorkflow.Result result = workflow.handle(
                    "这笔商品想退货", "tenant-demo", "marketplace", DATE);
            assertEquals("转人工", result.status());
            assertNull(result.answer());
            assertEquals(List.of(), result.transactionCitations());
        }
    }

    @Test
    void policyOnlyAnswerCannotInventTransactionCitation() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("售后与退款"), retriever,
                (question, hits, transactions) -> new PolicyAnswerAgent.AnswerDraft(
                        "这是某笔交易的结论。",
                        List.of("POL-MARKET-RETURNS@1.0.0#RET-001"),
                        List.of("TXN-0001"), false, ""), List.of());
        AftersalesWorkflow.Result result = workflow.handle(
                "这笔商品想退货", "tenant-demo", "marketplace", DATE);
        assertEquals("转人工", result.status());
        assertNull(result.answer());
    }

    @Test
    void personalizedTransferDoesNotRepeatUnsupportedModelInference() {
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> classified("售后与退款"), retriever,
                (question, hits, transactions) -> new PolicyAnswerAgent.AnswerDraft(
                        null, List.of(), List.of(), true,
                        "PAID 说明商品尚未签收，可以直接退货。"),
                List.of(transaction()));
        AftersalesWorkflow.Result result = workflow.handle(
                "这笔商品能退货吗", "tenant-demo", "marketplace", DATE);
        assertEquals("转人工", result.status());
        assertEquals("已核验交易记录，但签收、售后审核、退款流水或到账情况需要人工继续核对",
                result.reason());
        assertEquals(List.of(), result.transactionCitations());
    }

    @Test
    void unclearQuestionSkipsRetrievalAndAnswer() {
        AtomicBoolean called = new AtomicBoolean();
        AftersalesWorkflow workflow = new AftersalesWorkflow(
                question -> new TicketClassifier.Classification(
                        "需澄清", null, List.of("计费", "账号"), "请说明具体问题"),
                retriever,
                (question, hits) -> {
                    called.set(true);
                    return null;
                });

        AftersalesWorkflow.Result result = workflow.handle(
                "这个怎么办", "tenant-demo", "core-saas", DATE);
        assertEquals("需澄清", result.status());
        assertEquals(List.of("计费", "账号"), result.candidateCategories());
        assertEquals(false, called.get());
    }

    private static TicketClassifier.Classification classified(String category) {
        return new TicketClassifier.Classification("已分类", category, List.of(), "");
    }

    private static DemoOrderService.OrderRecord transaction() {
        return new DemoOrderService.OrderRecord("TXN-0001", "CUST-001", "SHOP-0001",
                "纯棉圆领短袖T恤 黑色 M", 1, 9900, 9900, "CNY", "PAID",
                LocalDateTime.of(2026, 11, 3, 10, 12));
    }
}
