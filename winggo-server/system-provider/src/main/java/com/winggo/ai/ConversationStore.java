package com.winggo.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winggo.common.*;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.*;

@Service
@EnableScheduling
@RequiredArgsConstructor
class ConversationStore {
    private final JdbcTemplate db;
    private final DeepSeek cloud;
    private final com.winggo.service.CacheService cache;
    private final ObjectMapper json;
    private final StringRedisTemplate redis;
    private static final String OWNER = " user_id=? AND role=? AND merchant_id=? AND updated_at>NOW()-INTERVAL 30 DAY";
    private static final String CACHE = "winggo:ai:context:";

    @PostConstruct void init() {
        try {
            new ResourceDatabasePopulator(new ClassPathResource("db/ai.sql")).execute(Objects.requireNonNull(db.getDataSource()));
        } catch (RuntimeException ignored) {
            // A restricted runtime user may already have the tables provisioned by a DBA.
        }
    }

    @Scheduled(fixedDelay = 3600000)
    void expire() {
        try {
            db.update("DELETE FROM ai_conversation WHERE updated_at<=NOW()-INTERVAL 30 DAY");
            db.update("DELETE FROM ai_usage_log WHERE created_at<=NOW()-INTERVAL 30 DAY");
        } catch (RuntimeException ignored) { /* no impact on business services */ }
    }

    private long shop(UserPrincipal u) {
        if (!u.isMerchant()) return 0;
        if (u.getMerchantId() == null || !"APPROVED".equals(u.getMerchantStatus()))
            throw new BusinessException(ErrorCode.ROLE_FORBIDDEN, "请先完成店铺审核");
        return u.getMerchantId();
    }

    String create(UserPrincipal u) {
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO ai_conversation(id,user_id,role,merchant_id) VALUES(?,?,?,?)", id,u.getUserId(),u.getRole(),shop(u));
        return id;
    }

    List<Map<String,Object>> list(UserPrincipal u) {
        return db.queryForList("SELECT id,title,updated_at FROM ai_conversation WHERE" + OWNER + " ORDER BY updated_at DESC LIMIT 100",
                u.getUserId(),u.getRole(),shop(u));
    }

    private void check(UserPrincipal u, String id) {
        if (db.queryForList("SELECT id FROM ai_conversation WHERE id=? AND" + OWNER,
                id,u.getUserId(),u.getRole(),shop(u)).isEmpty()) throw new BusinessException(ErrorCode.DATA_FORBIDDEN);
    }

    void remove(UserPrincipal u, String id) {
        if (db.update("DELETE FROM ai_conversation WHERE id=? AND" + OWNER,
                id,u.getUserId(),u.getRole(),shop(u)) == 0) throw new BusinessException(ErrorCode.DATA_FORBIDDEN);
        invalidate(id);
    }

    private void invalidate(String id) {
        try { redis.delete(CACHE + id); } catch (RuntimeException ignored) { /* short TTL, owner checked first */ }
    }

    List<Map<String,Object>> messages(UserPrincipal u, String id) {
        check(u,id);
        return db.queryForList("SELECT speaker,content,CAST(cards AS CHAR) cards,state FROM ai_message WHERE conversation_id=? ORDER BY id",id);
    }

    @Transactional
    public void begin(UserPrincipal u, String id, String request) {
        check(u,id);
        if (db.update("UPDATE ai_conversation SET active_request=?,updated_at=NOW(3) WHERE id=? AND (active_request IS NULL OR updated_at<NOW()-INTERVAL 3 MINUTE)",request,id) != 1)
            throw new BusinessException(ErrorCode.DATA_CONFLICT, "已有回答正在生成，请稍后再试");
        try {
            db.update("INSERT INTO ai_usage_log(user_id,request_id,state) VALUES(?,?,'STARTED')",u.getUserId(),request);
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(ErrorCode.DATA_CONFLICT, "该请求已经提交，请查看历史记录");
        }
    }

    List<Map<String,String>> context(UserPrincipal u, String id, int limit) {
        check(u,id);
        if (limit == 0) return List.of();
        try {
            String cached = redis.opsForValue().get(CACHE + id);
            if (cached != null) return json.readValue(cached, new TypeReference<>() {});
        } catch (Exception ignored) { /* SQL fallback */ }
        var rows = db.query("SELECT speaker,content FROM ai_message WHERE conversation_id=? AND state='CLOUD' ORDER BY id DESC LIMIT ?",
                (rs,i) -> Map.of("role",rs.getString(1),"content",rs.getString(2)), id,limit);
        Collections.reverse(rows);
        rows.removeIf(row -> DeepSeek.sensitive(row.get("content")));
        try { redis.opsForValue().set(CACHE + id, json.writeValueAsString(rows), Duration.ofMinutes(5)); }
        catch (Exception ignored) { /* optional cache */ }
        return rows;
    }

    @Transactional
    public void finish(UserPrincipal u, String id, String request, String question, String text, String cards,
                       String state, Integer tokens, long elapsed) {
        db.update("UPDATE ai_usage_log SET state=?,total_tokens=?,duration_ms=? WHERE user_id=? AND request_id=?",
                state,tokens,elapsed,u.getUserId(),request);
        int updated = db.update("""
                UPDATE ai_conversation SET active_request=NULL,updated_at=NOW(3),
                title=IF(title='新对话',LEFT(?,32),title) WHERE id=? AND active_request=?
                """, question,id,request);
        if (updated == 1 && !text.isBlank()) {
            db.update("""
                    INSERT INTO ai_message(conversation_id,request_id,speaker,content,cards,state)
                    VALUES(?,?,'user',?,'[]',?),(?,?,'assistant',?,?,?)
                    """,id,request,question,state,id,request,text,cards,state);
        }
        cache.afterCommit(() -> {
            invalidate(id);
            if (updated == 1 && "CLOUD".equals(state)) {
                try { context(u,id,cloud.historyLimit); }
                catch (RuntimeException ignored) { /* deleted or unavailable */ }
            }
        });
    }

    List<Map<String,Object>> usage() {
        return db.queryForList("""
                SELECT state,COUNT(*) requests,SUM(total_tokens) known_tokens,COUNT(*)-COUNT(total_tokens) unknown_usage,
                ROUND(AVG(duration_ms)) average_ms FROM ai_usage_log WHERE created_at>=CURDATE() GROUP BY state
                """);
    }
}
