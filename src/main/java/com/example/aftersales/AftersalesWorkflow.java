package com.example.aftersales;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 串起分类、政策检索、回答生成及引用校验。 */
public final class AftersalesWorkflow {

    private static final Logger LOG = LoggerFactory.getLogger(AftersalesWorkflow.class);
    static final String OUT_OF_SCOPE_REPLY = "你好！我是商城售后客服，暂时无法回答这个话题。你可以直接告诉我订单、支付、退换货、账号或商城使用中遇到的问题。";

    private final Function<String, TicketClassifier.Classification> classifier;
    private final PolicyRetriever retriever;
    private final BiFunction<String, List<PolicyRetriever.PolicyHit>,
            PolicyAnswerAgent.AnswerDraft> answerer;
    private final EvidenceAwareAnswerer evidenceAwareAnswerer;
    private final List<DemoOrderService.OrderRecord> transactions;

    @FunctionalInterface
    public interface EvidenceAwareAnswerer {
        PolicyAnswerAgent.AnswerDraft answer(String question,
                List<PolicyRetriever.PolicyHit> policies,
                List<DemoOrderService.OrderRecord> transactions);
    }

    public AftersalesWorkflow(
            Function<String, TicketClassifier.Classification> classifier,
            PolicyRetriever retriever,
            BiFunction<String, List<PolicyRetriever.PolicyHit>, PolicyAnswerAgent.AnswerDraft> answerer) {
        this.classifier = classifier;
        this.retriever = retriever;
        this.answerer = answerer;
        this.evidenceAwareAnswerer = null;
        this.transactions = List.of();
    }

    public AftersalesWorkflow(
            Function<String, TicketClassifier.Classification> classifier,
            PolicyRetriever retriever,
            EvidenceAwareAnswerer answerer,
            List<DemoOrderService.OrderRecord> transactions) {
        this.classifier = classifier;
        this.retriever = retriever;
        this.answerer = null;
        this.evidenceAwareAnswerer = answerer;
        this.transactions = List.copyOf(transactions);
    }

    public record Citation(String documentId, String documentTitle,
                           String version, String paragraphId) implements java.io.Serializable {
    }

    public record TransactionCitation(String transactionId, String sku) implements java.io.Serializable {
    }

    public record Result(String status, String category, String answer,
                         List<Citation> citations, List<TransactionCitation> transactionCitations,
                         List<String> candidateCategories, String reason) {
    }

    public Result handle(String question, String tenantId, String productId, LocalDate date) {
        if (question == null || question.isBlank() || tenantId == null || tenantId.isBlank()
                || productId == null || productId.isBlank() || date == null) {
            throw new IllegalArgumentException("问题、租户、产品和日期不能为空");
        }
        String category = null;
        try {
            TicketClassifier.Classification classification = classifier.apply(question);
            if (classification == null) {
                throw new IllegalStateException("分类没有返回结果");
            }
            if ("范围外".equals(classification.status())) {
                return new Result("范围外", null, OUT_OF_SCOPE_REPLY,
                        List.of(), List.of(), List.of(), "");
            }
            if ("需澄清".equals(classification.status())) {
                return new Result("需澄清", null, null, List.of(), List.of(),
                        classification.candidateCategories(), classification.reason());
            }
            if (!"已分类".equals(classification.status())) {
                throw new IllegalStateException("未知的分类状态");
            }
            category = classification.category();
            if ("售后与退款".equals(category)
                    && RefundIntentDetector.isRefundQuestion(question)) {
                return transfer(category,
                        "退款相关问题需要人工核对订单、售后申请和支付流水；当前机器人不会发起退款或承诺到账时间");
            }
            List<PolicyRetriever.PolicyHit> hits = retriever.search(
                    question, category, tenantId, productId, date, 3);
            if (hits.isEmpty()) {
                return transfer(category, "未找到适用的政策段落");
            }

            PolicyAnswerAgent.AnswerDraft draft = evidenceAwareAnswerer == null
                    ? answerer.apply(question, hits)
                    : evidenceAwareAnswerer.answer(question, hits, transactions);
            return validateDraft(category, draft, hits, transactions);
        } catch (RuntimeException e) {
            LOG.error("售后工单处理失败", e);
            return new Result("处理失败", category, null, List.of(), List.of(), List.of(),
                    "处理过程中发生错误，请转人工核查");
        }
    }

    /** Only evidence actually returned by the read-only tools may be cited. */
    static Result validateDraft(String category, PolicyAnswerAgent.AnswerDraft draft,
                                List<PolicyRetriever.PolicyHit> hits,
                                List<DemoOrderService.OrderRecord> transactions) {
            if (draft == null) {
                return transfer(category, "回答模型没有返回内容");
            }
            if (draft.needsHuman()) {
                if (!transactions.isEmpty()) {
                    return transfer(category,
                            "已核验交易记录，但签收、售后审核、退款流水或到账情况需要人工继续核对");
                }
                return transfer(category, draft.reason() == null || draft.reason().isBlank()
                        ? "需要人工核查" : draft.reason());
            }
            if (draft.answer() == null || draft.answer().isBlank()
                    || draft.citationIds() == null || draft.citationIds().isEmpty()) {
                return transfer(category, "回答缺少正文或引用");
            }
            if (draft.answer().length() > 4000) {
                return transfer(category, "回答超过长度限制，需要人工核查");
            }

            Map<String, PolicyRetriever.PolicyHit> allowed = hits.stream()
                    .collect(Collectors.toMap(PolicyRetriever.PolicyHit::citationId, hit -> hit));
            List<Citation> citations = new ArrayList<>();
            for (String citationId : new LinkedHashSet<>(draft.citationIds())) {
                PolicyRetriever.PolicyHit hit = allowed.get(citationId);
                if (hit == null) {
                    return transfer(category, "回答引用了本次检索结果之外的段落");
                }
                citations.add(new Citation(hit.documentId(), hit.documentTitle(),
                        hit.version(), hit.paragraphId()));
            }
            if (!transactions.isEmpty()
                    && (draft.transactionIds() == null || draft.transactionIds().isEmpty())) {
                return transfer(category, "针对交易的回答缺少交易记录引用");
            }
            Map<String, DemoOrderService.OrderRecord> allowedTransactions = transactions.stream()
                    .collect(Collectors.toMap(DemoOrderService.OrderRecord::transactionId,
                            transaction -> transaction));
            List<TransactionCitation> transactionCitations = new ArrayList<>();
            if (draft.transactionIds() != null) {
                for (String transactionId : new LinkedHashSet<>(draft.transactionIds())) {
                    DemoOrderService.OrderRecord transaction = allowedTransactions.get(transactionId);
                    if (transaction == null) {
                        return transfer(category, "回答引用了未授权的交易记录");
                    }
                    transactionCitations.add(new TransactionCitation(
                            transaction.transactionId(), transaction.sku()));
                }
            }
            return new Result("已回答", category, draft.answer().trim(),
                    List.copyOf(citations), List.copyOf(transactionCitations), List.of(), "");
    }

    static Result transfer(String category, String reason) {
        return new Result("转人工", category, null, List.of(), List.of(), List.of(), reason);
    }
}
