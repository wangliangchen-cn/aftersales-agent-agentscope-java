package com.example.aftersales;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.util.List;

/** 校验本地演示凭据，并在使用会话时复核账号是否仍有效。 */
@Service
public final class DemoAccountService {

    private final JdbcTemplate jdbc;

    public DemoAccountService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record AuthenticatedAccount(String accountId, String accountType, String displayName) {
    }

    public AuthenticatedAccount authenticate(String accountId, String password) {
        if (accountId == null || accountId.isBlank() || password == null || password.isBlank()) {
            return null;
        }
        List<AccountWithHash> accounts = jdbc.query(
                "SELECT account_id, account_type, password_salt, password_hash, "
                        + "password_iterations FROM demo_account WHERE account_id = ?",
                (rs, index) -> new AccountWithHash(rs.getString("account_id"),
                        rs.getString("account_type"), new DemoAccountInitializer.StoredHash(
                                rs.getBytes("password_salt"), rs.getBytes("password_hash"),
                                rs.getInt("password_iterations"))), accountId);
        if (accounts.size() != 1 || !matches(password, accounts.get(0).storedHash())) {
            return null;
        }
        return findActiveAccount(accountId);
    }

    public AuthenticatedAccount findActiveAccount(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            return null;
        }
        List<String> types = jdbc.query("SELECT account_type FROM demo_account WHERE account_id = ?",
                (rs, index) -> rs.getString(1), accountId);
        if (types.size() != 1) {
            return null;
        }
        String type = types.get(0);
        String table = "ADMIN".equals(type) ? "demo_admin" : "demo_customer";
        String idColumn = "ADMIN".equals(type) ? "admin_id" : "customer_id";
        String requiredScope = "ADMIN".equals(type) ? " AND access_scope = 'ALL_READ'" : "";
        List<String> names = jdbc.query("SELECT display_name FROM " + table
                        + " WHERE " + idColumn + " = ? AND active = TRUE" + requiredScope,
                (rs, index) -> rs.getString(1), accountId);
        return names.size() == 1
                ? new AuthenticatedAccount(accountId, type, names.get(0)) : null;
    }

    static boolean matches(String password, DemoAccountInitializer.StoredHash stored) {
        byte[] candidate = DemoAccountInitializer.hash(password, stored.salt(), stored.iterations());
        return MessageDigest.isEqual(candidate, stored.hash());
    }

    private record AccountWithHash(String id, String type,
                                   DemoAccountInitializer.StoredHash storedHash) {
    }
}
