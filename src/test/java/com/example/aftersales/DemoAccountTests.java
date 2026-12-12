package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoAccountTests {

    @TempDir
    Path tempDirectory;

    @Test
    void createsElevenAccountsWithHashedPasswordsAndKeepsThemOnRestart() throws Exception {
        String path = tempDirectory.resolve("shop").toAbsolutePath()
                .toString().replace('\\', '/');
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:file:" + path, "sa", "");
        new DemoDatabaseInitializer(source).afterPropertiesSet();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        Path credentials = tempDirectory.resolve("demo-accounts.md");

        new DemoAccountInitializer(jdbc, credentials.toString()).afterPropertiesSet();
        List<String> lines = Files.readAllLines(credentials);
        assertEquals(13, lines.size());
        assertEquals(11, jdbc.queryForObject("SELECT COUNT(*) FROM demo_account", Integer.class));
        assertEquals(10, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_account WHERE account_type = 'CUSTOMER'", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM demo_account WHERE account_type = 'ADMIN'", Integer.class));

        DemoAccountService service = new DemoAccountService(jdbc);
        for (int i = 2; i < lines.size(); i++) {
            String[] cells = lines.get(i).split("\\|");
            DemoAccountService.AuthenticatedAccount account =
                    service.authenticate(cells[1].trim(), cells[4].trim());
            assertNotNull(account);
            assertEquals(cells[1].trim(), account.accountId());
            assertEquals(cells[2].trim(), account.accountType());
            assertNull(service.authenticate(cells[1].trim(), "wrong-password"));
            byte[] storedHash = jdbc.queryForObject(
                    "SELECT password_hash FROM demo_account WHERE account_id = ?",
                    byte[].class, cells[1].trim());
            assertEquals(32, storedHash.length);
        }
        assertNull(service.authenticate("CUST-999", "wrong-password"));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("| ADMIN-001 | ADMIN |")));

        String initialFile = Files.readString(credentials);
        new DemoDatabaseInitializer(source).afterPropertiesSet();
        new DemoAccountInitializer(jdbc, credentials.toString()).afterPropertiesSet();
        assertEquals(initialFile, Files.readString(credentials));
        assertEquals(11, jdbc.queryForObject("SELECT COUNT(*) FROM demo_account", Integer.class));
    }
}
