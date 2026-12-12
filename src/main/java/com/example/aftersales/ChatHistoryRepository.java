package com.example.aftersales;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 已登录账号的持久化聊天记录。账号条件始终由服务端登录会话提供。 */
@Repository
public class ChatHistoryRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final boolean postgres;

    public ChatHistoryRepository(JdbcTemplate jdbc, ObjectMapper json, Environment environment) {
        this.jdbc = jdbc;
        this.json = json;
        this.postgres = environment.acceptsProfiles(Profiles.of("cloud"));
    }

    public record StoredMessage(long id, ChatController.ChatMessage message) {
    }

    public record Page(List<ChatController.ChatMessage> messages, Long nextBefore) {
    }

    public Page page(String accountId, Long before, int limit) {
        String query = """
                SELECT id, role, message_text, status, category, citations_json,
                       transaction_citations_json, request_id
                FROM customer_chat_message WHERE account_id = ?
                """ + (before == null ? "" : " AND id < ?") + " ORDER BY id DESC LIMIT ?";
        List<StoredMessage> descending = before == null
                ? jdbc.query(query, (rs, rowNum) -> map(rs), accountId, limit + 1)
                : jdbc.query(query, (rs, rowNum) -> map(rs), accountId, before, limit + 1);
        boolean hasMore = descending.size() > limit;
        List<StoredMessage> selected = descending.subList(0, Math.min(limit, descending.size()));
        Long next = hasMore ? selected.get(selected.size() - 1).id() : null;
        List<StoredMessage> ascending = new ArrayList<>(selected);
        Collections.reverse(ascending);
        List<ChatController.ChatMessage> messages = ascending.stream()
                .map(StoredMessage::message).toList();
        return new Page(messages, next);
    }

    public String pendingQuestion(String accountId) {
        return jdbc.query("SELECT pending_question FROM customer_chat_context WHERE account_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, accountId);
    }

    @Transactional
    public void append(String accountId, String userText, ChatController.ChatMessage reply,
                       String pendingQuestion) {
        insert(accountId, new ChatController.ChatMessage("user", userText, null, null,
                List.of(), List.of(), null));
        insert(accountId, reply);
        if (postgres) {
            jdbc.update("""
                    INSERT INTO customer_chat_context (account_id, pending_question) VALUES (?, ?)
                    ON CONFLICT (account_id) DO UPDATE SET pending_question = EXCLUDED.pending_question
                    """, accountId, pendingQuestion);
        } else {
            jdbc.update("MERGE INTO customer_chat_context (account_id, pending_question) KEY (account_id) VALUES (?, ?)",
                    accountId, pendingQuestion);
        }
    }

    private void insert(String accountId, ChatController.ChatMessage message) {
        jdbc.update("""
                INSERT INTO customer_chat_message
                (account_id, role, message_text, status, category, citations_json,
                 transaction_citations_json, request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, accountId, message.role(), message.text(), message.status(), message.category(),
                json.writeValueAsString(message.citations()),
                json.writeValueAsString(message.transactionCitations()), message.requestId());
    }

    private StoredMessage map(ResultSet rs) throws SQLException {
        var citationsType = json.getTypeFactory().constructCollectionType(
                List.class, AftersalesWorkflow.Citation.class);
        var transactionsType = json.getTypeFactory().constructCollectionType(
                List.class, AftersalesWorkflow.TransactionCitation.class);
        return new StoredMessage(rs.getLong("id"), new ChatController.ChatMessage(
                rs.getString("role"), rs.getString("message_text"), rs.getString("status"),
                rs.getString("category"), json.readValue(rs.getString("citations_json"), citationsType),
                json.readValue(rs.getString("transaction_citations_json"), transactionsType),
                rs.getString("request_id")));
    }
}
