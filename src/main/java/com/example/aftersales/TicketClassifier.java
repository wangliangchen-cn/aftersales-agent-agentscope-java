package com.example.aftersales;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.tracing.OtelTracingMiddleware;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/** 先识别是否属于商城售后，再将售后问题分到五类之一。 */
public final class TicketClassifier implements AutoCloseable {

    private static final Set<String> CATEGORIES = Set.of(
            "订单与支付", "售后与退款", "账号", "系统故障", "通用咨询");

    private final ReActAgent agent = ReActAgent.builder()
            .name("ticket-classifier")
            .sysPrompt("""
                    你负责网购商城售后工单分类，只做分类，不回答用户问题。
                    主类别只能是：订单与支付、售后与退款、账号、系统故障、通用咨询。
                    订单与支付：下单、订单修改或取消、订单金额、优惠、付款、发票；不包含退款。
                    售后与退款：商品退货、换货、维修、质量售后、退款申请、退款金额、
                    退款方式或到账进度，以及退货寄回的物流；取消订单后的退款也归此类。
                    账号：登录、密码、个人资料、身份验证、账号安全。
                    系统故障：商城页面、APP、接口报错或不可用，按钮无法提交等技术故障；
                    正常的支付拒绝或售后审核不通过不是系统故障。
                    通用咨询：商品规格和库存、普通发货配送、客服时间等一般咨询；
                    不包含退换货、退款或退货寄回物流。
                    问候、天气、新闻、写代码等与商城购物或售后无关的话题，outOfScope=true，
                    category 设为 null 或空字符串，needsClarification=false。这不是通用咨询，也不需要转人工。
                    “你好啊，今天天气怎么样”属于范围外；“天气原因导致订单延误怎么办”属于通用咨询。
                    边界示例：
                    “我上周买的鞋想退货”→售后与退款；“取消订单后钱没到账”→售后与退款；
                    “支付被拒绝”→订单与支付；“支付页面报500”→系统故障；
                    “退货快递单号怎么填”→售后与退款；“新买的商品什么时候送到”→通用咨询。
                    同时涉及多类时，按用户当前最想解决的问题选一个主类别；
                    两个独立诉求无法确定主次时要求澄清，不要因为含有“钱”就一律归订单与支付。
                    若问题含糊到无法判断主诉求，needsClarification 为 true，category 留空，
                    candidateCategories 填可能的类别；不能把含糊问题默认归为通用。
                    能判断时 needsClarification 为 false，category 严格填上述五类之一，
                    candidateCategories 填空列表。reason 用一句话说明判定依据。
                    """)
            .model("deepseek:deepseek-flash")
            .maxIters(2)
            .middleware(new OtelTracingMiddleware())
            .build();

    /** AgentScope 根据这个结构要求模型返回字段。 */
    public record ModelResult(String category, boolean needsClarification,
                              List<String> candidateCategories, String reason,
                              boolean outOfScope) {
        public ModelResult(String category, boolean needsClarification,
                           List<String> candidateCategories, String reason) {
            this(category, needsClarification, candidateCategories, reason, false);
        }
    }

    public record Classification(String status, String category,
                                 List<String> candidateCategories, String reason) {
    }

    public Classification classify(String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("工单内容不能为空");
        }

        Msg response = agent.call(List.of(new UserMessage(question)), ModelResult.class)
                .block(Duration.ofSeconds(60));
        if (response == null) {
            throw new IllegalStateException("分类模型没有返回结果");
        }
        return validate(response.getStructuredData(ModelResult.class));
    }

    /** 应用层校验模型输出，避免无效类别进入后续检索流程。 */
    static Classification validate(ModelResult result) {
        if (result == null) {
            throw new IllegalStateException("分类模型没有返回结构化结果");
        }
        String reason = result.reason() == null ? "" : result.reason().trim();
        if (result.outOfScope()) {
            if (result.needsClarification()
                    || (result.category() != null && !result.category().isBlank())) {
                throw new IllegalStateException("范围外问题不能同时指定售后类别或追问");
            }
            return new Classification("范围外", null, List.of(), reason);
        }
        if (result.needsClarification()) {
            List<String> candidates = result.candidateCategories() == null
                    ? List.of() : result.candidateCategories();
            if (candidates.stream().anyMatch(category -> category == null
                    || !CATEGORIES.contains(category))) {
                throw new IllegalStateException("分类模型返回了无效的候选类别");
            }
            return new Classification("需澄清", null, List.copyOf(candidates), reason);
        }
        if (result.category() == null || !CATEGORIES.contains(result.category())) {
            throw new IllegalStateException("分类模型返回了无效的主类别: " + result.category());
        }
        return new Classification("已分类", result.category(), List.of(), reason);
    }

    @Override
    public void close() {
        agent.close();
    }
}
