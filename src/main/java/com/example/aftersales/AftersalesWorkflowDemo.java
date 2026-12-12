package com.example.aftersales;

import java.time.LocalDate;

/** 在 IDEA 中运行完整链路；租户和产品在正式接口中应来自已验证的身份。 */
public class AftersalesWorkflowDemo {

    public static void main(String[] args) {
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            System.err.println("请在运行环境中设置 DEEPSEEK_API_KEY。");
            return;
        }
        String question = args.length > 0 ? args[0] : "我想查看上个月的发票";
        String tenantId = args.length > 1 ? args[1] : "tenant-demo";
        String productId = args.length > 2 ? args[2] : "core-saas";

        try (TicketClassifier classifier = new TicketClassifier();
             PolicyAnswerAgent answerAgent = new PolicyAnswerAgent()) {
            AftersalesWorkflow workflow = new AftersalesWorkflow(classifier::classify,
                    new PolicyRetriever(new PolicyRepository()), answerAgent::answer);
            AftersalesWorkflow.Result result = workflow.handle(
                    question, tenantId, productId, LocalDate.now());

            System.out.println("问题：" + question);
            System.out.println("状态：" + result.status());
            System.out.println("类别：" + result.category());
            if (result.answer() != null) {
                System.out.println("回答：" + result.answer());
            }
            for (AftersalesWorkflow.Citation citation : result.citations()) {
                System.out.printf("来源：%s（%s v%s，段落 %s）%n",
                        citation.documentTitle(), citation.documentId(),
                        citation.version(), citation.paragraphId());
            }
            if (!result.candidateCategories().isEmpty()) {
                System.out.println("候选类别：" + result.candidateCategories());
            }
            if (!result.reason().isBlank()) {
                System.out.println("原因：" + result.reason());
            }
        }
    }
}
