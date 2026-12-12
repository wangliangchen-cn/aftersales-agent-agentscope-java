package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
class AdminReadServiceTests {

    @Autowired
    AdminReadService adminReadService;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void oneAdminCanReadAllDemoBusinessRecords() {
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM demo_admin", Integer.class));
        assertEquals(10, jdbc.queryForObject("SELECT COUNT(*) FROM demo_customer", Integer.class));

        AdminReadService.Snapshot snapshot = adminReadService.snapshot("ADMIN-001");
        assertEquals(10, snapshot.categories().size());
        assertEquals(500, snapshot.products().size());
        assertEquals(10, snapshot.customers().size());
        assertEquals(18, snapshot.transactions().size());
        assertEquals("SHOP-0001", snapshot.products().get(0).sku());
        assertEquals("CUST-001", snapshot.customers().get(0).customerId());
    }

    @Test
    void buyerIdOrUnknownAdminCannotReadAllRecords() {
        assertThrows(SecurityException.class, () -> adminReadService.snapshot("CUST-001"));
        assertThrows(SecurityException.class, () -> adminReadService.snapshot("ADMIN-999"));
        assertThrows(SecurityException.class, () -> adminReadService.snapshot(""));
    }
}
