package com.example.aftersales;

/** 在 IDEA 中单独运行，体验一条工单的分类。 */
public class TicketClassificationDemo {

    public static void main(String[] args) {
        if (System.getenv("DEEPSEEK_API_KEY") == null
                || System.getenv("DEEPSEEK_API_KEY").isBlank()) {
            System.err.println("请在此运行配置中设置 DEEPSEEK_API_KEY。");
            return;
        }

        String question = args.length == 0
                ? "我上周买的鞋想退货"
                : String.join(" ", args);

        try (TicketClassifier classifier = new TicketClassifier()) {
            TicketClassifier.Classification result = classifier.classify(question);
            System.out.println("问题：" + question);
            System.out.println("状态：" + result.status());
            System.out.println("类别：" + (result.category() == null ? "待澄清" : result.category()));
            if (!result.candidateCategories().isEmpty()) {
                System.out.println("候选类别：" + result.candidateCategories());
            }
            System.out.println("原因：" + result.reason());
        }
    }
}
