package com.example.aftersales;

import java.time.LocalDate;
import java.util.List;

/** 在 IDEA 中运行，不调用模型；只核对政策检索和引用定位。 */
public class PolicySearchDemo {

    public static void main(String[] args) {
        String question = args.length > 0 ? args[0] : "我想查看上个月的发票";
        String category = args.length > 1 ? args[1] : "计费";
        String tenantId = args.length > 2 ? args[2] : "tenant-demo";
        String productId = args.length > 3 ? args[3] : "core-saas";

        PolicyRepository repository = new PolicyRepository();
        PolicyRetriever retriever = new PolicyRetriever(repository);
        List<PolicyRetriever.PolicyHit> hits = retriever.search(
                question, category, tenantId, productId, LocalDate.now(), 3);

        System.out.println("问题：" + question);
        System.out.println("租户：" + tenantId + "；产品：" + productId + "；类别：" + category);
        if (hits.isEmpty()) {
            System.out.println("未找到适用的政策段落，需要澄清或转人工。");
            return;
        }
        for (PolicyRetriever.PolicyHit hit : hits) {
            System.out.printf("来源：%s（%s v%s，段落 %s）%n",
                    hit.documentTitle(), hit.documentId(), hit.version(), hit.paragraphId());
            System.out.println("规则：" + hit.text());
            System.out.println();
        }
    }
}
