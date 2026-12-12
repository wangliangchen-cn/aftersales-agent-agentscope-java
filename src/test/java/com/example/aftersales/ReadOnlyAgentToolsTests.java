package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.SocketTimeoutException;
import java.sql.SQLSyntaxErrorException;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class ReadOnlyAgentToolsTests {
    @Autowired DemoOrderService orders;
    @Autowired DemoAccountService accounts;
    @Autowired JdbcTemplate jdbc;

    private ReadOnlyAgentTools tools(String accountId) {
        return new ReadOnlyAgentTools(new PolicyRetriever(new PolicyRepository()), orders,
                jdbc, accounts.findActiveAccount(accountId), "售后与退款", "tenant-demo",
                "marketplace", LocalDate.of(2026, 12, 9),
                System.nanoTime() + 30_000_000_000L);
    }

    @Test
    void registersExactlyFourReadOnlyToolsWithGeneratedSchemas() {
        var registry = tools("CUST-001").toolkit();
        assertEquals(ReadOnlyAgentTools.NAMES, registry.getToolNames());
        assertEquals(4, registry.getToolSchemas().size());
        var orderSchema = registry.getToolSchemas().stream()
                .filter(schema -> "get_my_order".equals(schema.getName())).findFirst().orElseThrow();
        assertTrue(orderSchema.getParameters().containsKey("properties"));
        assertTrue(orderSchema.getParameters().toString().contains("transaction_id"));
        assertEquals(null, registry.getTool("delete_order"));
    }

    @Test
    void onlyAuthorizedOrdersBecomeEvidence() {
        var tools = tools("CUST-001");
        assertTrue(tools.getMyOrder("TXN-0013").contains("无权查询"));
        assertTrue(tools.orderEvidence().isEmpty());
        assertTrue(tools.getMyOrder("TXN-0001").contains("TXN-0001"));
        assertEquals("TXN-0001", tools.orderEvidence().get(0).transactionId());
    }

    @Test
    void rejectsInvalidParametersAndStopsAfterFiveCalls() {
        var tools = tools("CUST-001");
        assertThrows(IllegalArgumentException.class, () -> tools.getMyOrder("TXN-0013 OR 1=1"));
        assertEquals(0, tools.retryCount());
        for (int i = 1; i < 5; i++) tools.listMyOrders();
        assertThrows(IllegalStateException.class, tools::listMyOrders);
        assertEquals(0, tools.retryCount());
    }

    @Test
    void policyAndProductQueriesReturnOnlyReadEvidence() {
        var tools = tools("CUST-001");
        assertTrue(tools.searchPolicy("退货需要什么资料").contains("证据ID"));
        assertFalse(tools.policyEvidence().isEmpty());
        assertTrue(tools.searchProduct("SHOP-0001").contains("SHOP-0001"));
        assertEquals("SHOP-0001", tools.productEvidence().get(0).sku());
        assertThrows(IllegalArgumentException.class, () -> tools.searchProduct("%".repeat(81)));
    }

    @Test
    void onlyTemporaryInfrastructureErrorsAreRetryable() {
        assertTrue(ReadOnlyAgentTools.isTransient(new RuntimeException(new SocketTimeoutException())));
        assertFalse(ReadOnlyAgentTools.isTransient(new RuntimeException(new SQLSyntaxErrorException())));
        assertFalse(ReadOnlyAgentTools.isTransient(new IllegalArgumentException("bad argument")));
        assertFalse(ReadOnlyAgentTools.isTransient(new SecurityException("forbidden")));
    }

    @Test
    void onlyPlainOrderFactsCanUseTransactionEvidenceWithoutPolicy() {
        assertTrue(ReadOnlyReActAnswer.isPlainOrderFactQuestion(
                "TXN-0001这笔订单买了什么？", "订单与支付"));
        assertFalse(ReadOnlyReActAnswer.isPlainOrderFactQuestion(
                "TXN-0001的发票在哪？", "订单与支付"));
        assertFalse(ReadOnlyReActAnswer.isPlainOrderFactQuestion(
                "TXN-0001的商品能退货吗？", "售后与退款"));
        assertTrue(ReadOnlyReActAnswer.isPlainProductFactQuestion(
                "SHOP-0001现在价格和库存多少？", "通用咨询"));
        assertFalse(ReadOnlyReActAnswer.isPlainProductFactQuestion(
                "SHOP-0001能退货吗？", "售后与退款"));
    }
}
