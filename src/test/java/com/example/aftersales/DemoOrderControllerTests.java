package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoOrderControllerTests {

    @TempDir
    Path tempDirectory;

    @Test
    void customersSeeOnlyTheirOwnRecordsWhileAdminSeesAll() throws Exception {
        String databasePath = tempDirectory.resolve("shop").toAbsolutePath()
                .toString().replace('\\', '/');
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:file:" + databasePath, "sa", "");
        new DemoDatabaseInitializer(source).afterPropertiesSet();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        Path credentialsFile = tempDirectory.resolve("demo-accounts.md");
        new DemoAccountInitializer(jdbc, credentialsFile.toString()).afterPropertiesSet();
        List<String> credentials = Files.readAllLines(credentialsFile);

        DemoAccountService accounts = new DemoAccountService(jdbc);
        DemoSessionService sessions = new DemoSessionService(accounts);
        DemoAuthController auth = new DemoAuthController(accounts, sessions);
        DemoOrderController controller = new DemoOrderController(
                sessions, new DemoOrderService(jdbc));
        DemoAdminController adminController = new DemoAdminController(
                sessions, new AdminReadService(jdbc));
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertEquals(HttpStatus.UNAUTHORIZED, controller.list(20, 0, request).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                controller.find("TXN-0001", request).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, adminController.snapshot(request).getStatusCode());

        login(auth, request, credentials, "CUST-001");
        DemoOrderService.OrderPage buyerPage = (DemoOrderService.OrderPage)
                controller.list(20, 0, request).getBody();
        assertNotNull(buyerPage);
        assertEquals(3, buyerPage.total());
        assertEquals(3, buyerPage.items().size());
        assertTrue(buyerPage.items().stream().allMatch(order ->
                "CUST-001".equals(order.customerId())));
        assertEquals(HttpStatus.OK, controller.find("TXN-0001", request).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.find("TXN-0004", request).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.list(101, 0, request).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, adminController.snapshot(request).getStatusCode());

        login(auth, request, credentials, "CUST-005");
        DemoOrderService.OrderPage emptyPage = (DemoOrderService.OrderPage)
                controller.list(20, 0, request).getBody();
        assertNotNull(emptyPage);
        assertEquals(0, emptyPage.total());
        assertTrue(emptyPage.items().isEmpty());

        login(auth, request, credentials, "ADMIN-001");
        DemoOrderService.OrderPage adminPage = (DemoOrderService.OrderPage)
                controller.list(5, 5, request).getBody();
        assertNotNull(adminPage);
        assertEquals(18, adminPage.total());
        assertEquals(5, adminPage.items().size());
        assertEquals(HttpStatus.OK, controller.find("TXN-0004", request).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.find("TXN-9999", request).getStatusCode());
        AdminReadService.Snapshot snapshot = (AdminReadService.Snapshot)
                adminController.snapshot(request).getBody();
        assertNotNull(snapshot);
        assertEquals(10, snapshot.categories().size());
        assertEquals(500, snapshot.products().size());
        assertEquals(10, snapshot.customers().size());
        assertEquals(18, snapshot.transactions().size());

        jdbc.update("UPDATE demo_admin SET active = FALSE WHERE admin_id = 'ADMIN-001'");
        assertEquals(HttpStatus.UNAUTHORIZED, controller.list(20, 0, request).getStatusCode());
    }

    private static void login(DemoAuthController auth, MockHttpServletRequest request,
                              List<String> credentials, String accountId) {
        String password = credentials.stream().skip(2)
                .map(line -> line.split("\\|"))
                .filter(cells -> cells[1].trim().equals(accountId))
                .map(cells -> cells[4].trim()).findFirst().orElseThrow();
        assertEquals(HttpStatus.OK, auth.login(
                new DemoAuthController.LoginRequest(accountId, password), request).getStatusCode());
    }
}
