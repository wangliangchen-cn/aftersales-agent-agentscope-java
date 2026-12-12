package com.example.aftersales;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 只记录有限枚举标签，不把问题、交易号或用户身份写入指标。 */
@Component
public final class TicketMetrics {

    private static final Set<String> CATEGORIES = Set.of(
            "订单与支付", "售后与退款", "账号", "系统故障", "通用咨询");
    private static final Set<String> STATUSES = Set.of(
            "已分类", "需澄清", "已回答", "范围外", "转人工", "处理失败", "服务繁忙");

    private final MeterRegistry registry;

    public TicketMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void record(String operation, String status, String category, long startedNanos) {
        String safeCategory = category != null && CATEGORIES.contains(category) ? category : "无";
        String safeStatus = status != null && STATUSES.contains(status) ? status : "处理失败";
        Timer.builder("aftersales.ticket.requests")
                .description("工单分类或回答的处理次数与耗时")
                .tag("operation", operation)
                .tag("status", safeStatus)
                .tag("category", safeCategory)
                .register(registry)
                .record(System.nanoTime() - startedNanos, TimeUnit.NANOSECONDS);
    }
}
