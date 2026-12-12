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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DemoAuthControllerTests {

    @TempDir
    Path tempDirectory;

    @Test
    void loginCreatesSessionAndLogoutOrDeactivationRevokesIt() throws Exception {
        String databasePath = tempDirectory.resolve("shop").toAbsolutePath()
                .toString().replace('\\', '/');
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:file:" + databasePath, "sa", "");
        new DemoDatabaseInitializer(source).afterPropertiesSet();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        Path credentialsFile = tempDirectory.resolve("demo-accounts.md");
        new DemoAccountInitializer(jdbc, credentialsFile.toString()).afterPropertiesSet();
        List<String> lines = Files.readAllLines(credentialsFile);
        String buyerPassword = passwordFor(lines, "CUST-001");
        String adminPassword = passwordFor(lines, "ADMIN-001");

        DemoAccountService accounts = new DemoAccountService(jdbc);
        DemoAuthController controller = new DemoAuthController(
                accounts, new DemoSessionService(accounts));
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertEquals(HttpStatus.UNAUTHORIZED, controller.me(request).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.login(
                new DemoAuthController.LoginRequest("CUST-001", "wrong-password"),
                request).getStatusCode());
        assertNull(request.getSession(false));

        var buyerLogin = controller.login(
                new DemoAuthController.LoginRequest("CUST-001", buyerPassword), request);
        assertEquals(HttpStatus.OK, buyerLogin.getStatusCode());
        assertEquals("CUSTOMER", ((DemoAccountService.AuthenticatedAccount)
                buyerLogin.getBody()).accountType());
        String buyerSessionId = request.getSession(false).getId();
        assertEquals("CUST-001", ((DemoAccountService.AuthenticatedAccount)
                controller.me(request).getBody()).accountId());

        var adminLogin = controller.login(
                new DemoAuthController.LoginRequest("ADMIN-001", adminPassword), request);
        assertEquals(HttpStatus.OK, adminLogin.getStatusCode());
        assertNotEquals(buyerSessionId, request.getSession(false).getId());
        assertEquals("ADMIN", ((DemoAccountService.AuthenticatedAccount)
                controller.me(request).getBody()).accountType());

        jdbc.update("UPDATE demo_admin SET active = FALSE WHERE admin_id = 'ADMIN-001'");
        assertEquals(HttpStatus.UNAUTHORIZED, controller.me(request).getStatusCode());
        jdbc.update("UPDATE demo_admin SET active = TRUE WHERE admin_id = 'ADMIN-001'");
        assertEquals(HttpStatus.OK, controller.login(
                new DemoAuthController.LoginRequest("CUST-001", buyerPassword),
                request).getStatusCode());
        assertEquals(HttpStatus.NO_CONTENT, controller.logout(request).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.me(request).getStatusCode());
    }

    private static String passwordFor(List<String> lines, String accountId) {
        return lines.stream().skip(2)
                .map(line -> line.split("\\|"))
                .filter(cells -> cells[1].trim().equals(accountId))
                .map(cells -> cells[4].trim())
                .findFirst().orElseThrow();
    }
}
