package com.example.aftersales;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Profile;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 为本地演示买家和管理员创建账号；明文仅保存在忽略提交的本地文件。 */
@Component
@Profile("!cloud")
@DependsOn("demoDatabaseInitializer")
public final class DemoAccountInitializer implements InitializingBean {

    private static final String HEADER = "| 账号 ID | 类型 | 姓名 | 测试密码 |";
    private static final String SEPARATOR = "| --- | --- | --- | --- |";
    private static final int ITERATIONS = 120_000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final Path credentialsFile;

    public DemoAccountInitializer(JdbcTemplate jdbc,
            @Value("${aftersales.demo.credentials-file}") String credentialsFile) {
        this.jdbc = jdbc;
        this.credentialsFile = Path.of(credentialsFile).toAbsolutePath().normalize();
    }

    @Override
    public void afterPropertiesSet() throws IOException {
        List<AccountRow> expected = expectedAccounts();
        if (!Files.exists(credentialsFile)) {
            Integer existing = jdbc.queryForObject("SELECT COUNT(*) FROM demo_account", Integer.class);
            if (existing != null && existing > 0) {
                throw new IllegalStateException("本地测试账号文件缺失，已有密码无法从数据库还原: "
                        + credentialsFile);
            }
            writeInitialFile(expected);
        }

        List<CredentialRow> credentials = readCredentials();
        if (credentials.size() != expected.size()) {
            throw new IllegalStateException("本地测试账号数量与数据库用户数量不一致: " + credentialsFile);
        }
        Set<String> actualIds = new HashSet<>();
        for (CredentialRow row : credentials) {
            if (!actualIds.add(row.accountId())) {
                throw new IllegalStateException("本地测试账号 ID 重复: " + row.accountId());
            }
            boolean known = expected.stream().anyMatch(account -> account.id().equals(row.accountId())
                    && account.type().equals(row.accountType()));
            if (!known) {
                throw new IllegalStateException("本地测试账号与数据库用户不匹配: " + row.accountId());
            }
            List<StoredHash> stored = jdbc.query(
                    "SELECT password_salt, password_hash, password_iterations FROM demo_account "
                            + "WHERE account_id = ? AND account_type = ?",
                    (rs, index) -> new StoredHash(rs.getBytes("password_salt"),
                            rs.getBytes("password_hash"), rs.getInt("password_iterations")),
                    row.accountId(), row.accountType());
            if (stored.isEmpty()) {
                byte[] salt = new byte[16];
                RANDOM.nextBytes(salt);
                jdbc.update("INSERT INTO demo_account(account_id, account_type, password_salt, "
                                + "password_hash, password_iterations) VALUES (?, ?, ?, ?, ?)",
                        row.accountId(), row.accountType(), salt,
                        hash(row.password(), salt, ITERATIONS), ITERATIONS);
            } else if (!DemoAccountService.matches(row.password(), stored.get(0))) {
                throw new IllegalStateException("本地测试账号文件与数据库中的密码不一致: "
                        + row.accountId());
            }
        }
    }

    private List<AccountRow> expectedAccounts() {
        List<AccountRow> rows = new ArrayList<>();
        rows.addAll(jdbc.query(
                "SELECT customer_id, display_name FROM demo_customer ORDER BY customer_id",
                (rs, index) -> new AccountRow(rs.getString(1), "CUSTOMER", rs.getString(2))));
        rows.addAll(jdbc.query(
                "SELECT admin_id, display_name FROM demo_admin ORDER BY admin_id",
                (rs, index) -> new AccountRow(rs.getString(1), "ADMIN", rs.getString(2))));
        return rows;
    }

    private void writeInitialFile(List<AccountRow> accounts) throws IOException {
        Files.createDirectories(credentialsFile.getParent());
        StringBuilder content = new StringBuilder(HEADER).append('\n')
                .append(SEPARATOR).append('\n');
        for (AccountRow account : accounts) {
            byte[] random = new byte[18];
            RANDOM.nextBytes(random);
            String password = "Demo#" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            content.append("| ").append(account.id()).append(" | ")
                    .append(account.type()).append(" | ")
                    .append(account.displayName()).append(" | ")
                    .append(password).append(" |\n");
        }
        Files.writeString(credentialsFile, content, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private List<CredentialRow> readCredentials() throws IOException {
        List<String> lines = Files.readAllLines(credentialsFile, StandardCharsets.UTF_8);
        if (lines.size() < 2 || !HEADER.equals(lines.get(0))
                || !SEPARATOR.equals(lines.get(1))) {
            throw new IllegalStateException("本地测试账号文件表头错误: " + credentialsFile);
        }
        List<CredentialRow> rows = new ArrayList<>();
        for (int i = 2; i < lines.size(); i++) {
            String[] cells = lines.get(i).split("\\|", -1);
            if (cells.length != 6 || !cells[0].isBlank() || !cells[5].isBlank()) {
                throw new IllegalStateException("本地测试账号文件第 " + (i + 1) + " 行错误");
            }
            String accountId = cells[1].trim();
            String accountType = cells[2].trim();
            String password = cells[4].trim();
            if (accountId.isBlank() || accountType.isBlank() || password.length() < 16) {
                throw new IllegalStateException("本地测试账号文件第 " + (i + 1) + " 行错误");
            }
            rows.add(new CredentialRow(accountId, accountType, password));
        }
        return rows;
    }

    static byte[] hash(String password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("无法生成测试账号密码摘要", e);
        } finally {
            spec.clearPassword();
        }
    }

    private record AccountRow(String id, String type, String displayName) {
    }

    private record CredentialRow(String accountId, String accountType, String password) {
    }

    record StoredHash(byte[] salt, byte[] hash, int iterations) {
    }
}
