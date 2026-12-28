-- M-11 增量迁移，在当前 WingGo 库执行。不会改写订单、用户或调度表。
CREATE TABLE IF NOT EXISTS ai_conversation (
 id CHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, role VARCHAR(20) NOT NULL,
 merchant_id BIGINT NOT NULL DEFAULT 0, title VARCHAR(80) NOT NULL DEFAULT '新对话',
 active_request CHAR(36), updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 INDEX owner_idx(user_id,role,merchant_id,updated_at), INDEX retention_idx(updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_message (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, conversation_id CHAR(36) NOT NULL,
 request_id CHAR(36) NOT NULL, speaker VARCHAR(10) NOT NULL, content TEXT NOT NULL,
 cards JSON NOT NULL, state VARCHAR(24) NOT NULL, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 INDEX history_idx(conversation_id,id), FOREIGN KEY (conversation_id) REFERENCES ai_conversation(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS ai_usage_log (
 user_id BIGINT NOT NULL, request_id CHAR(36) NOT NULL, state VARCHAR(24) NOT NULL,
 total_tokens INT, duration_ms BIGINT, created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id,request_id), INDEX usage_idx(created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
