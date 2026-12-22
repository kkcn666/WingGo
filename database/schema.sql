-- =====================================================================
-- 翼递 WingGo · MySQL 8.0 数据库结构（DDL）
-- 说明：本脚本可直接在 MySQL 8.0+ 执行；重复执行会重建 winggo 库中的业务表。
-- 字符集：utf8mb4 / utf8mb4_unicode_ci；时间语义：Asia/Shanghai。
-- 生成时间：2026-12-20；与 docs/接口与数据契约.md v1.0、docs/04_详细设计说明书.md 对齐。
-- =====================================================================

CREATE DATABASE IF NOT EXISTS winggo
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE winggo;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS status_transition_log;
DROP TABLE IF EXISTS delivery_exception;
DROP TABLE IF EXISTS review;
DROP TABLE IF EXISTS trace_point;
DROP TABLE IF EXISTS delivery_task;
DROP TABLE IF EXISTS order_item;
DROP TABLE IF EXISTS orders;
DROP TABLE IF EXISTS drone;
DROP TABLE IF EXISTS drone_nest;
DROP TABLE IF EXISTS dish;
DROP TABLE IF EXISTS dish_category;
DROP TABLE IF EXISTS merchant;
DROP TABLE IF EXISTS consumer_address;
DROP TABLE IF EXISTS sys_user;

SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- 1. 用户表：三类角色统一认证，角色以数据库为准，禁止前端自报。
-- ---------------------------------------------------------------------
CREATE TABLE sys_user (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户主键',
  username VARCHAR(30) NOT NULL COMMENT '登录用户名',
  phone VARCHAR(20) NOT NULL COMMENT '手机号（登录/联系）',
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 口令哈希，禁止存明文',
  nickname VARCHAR(50) NOT NULL COMMENT '昵称/联系人称呼',
  role VARCHAR(20) NOT NULL COMMENT '角色：CUSTOMER/MERCHANT/ADMIN',
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态：ACTIVE/DISABLED',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_username (username),
  UNIQUE KEY uk_user_phone (phone),
  KEY idx_user_role (role),
  CONSTRAINT chk_user_role CHECK (role IN ('CUSTOMER', 'MERCHANT', 'ADMIN')),
  CONSTRAINT chk_user_status CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统用户（消费者/商家/管理员）';

-- ---------------------------------------------------------------------
-- 2. 消费者地址：仅本人可操作；首个地址或设默认由应用层在事务内维护。
-- ---------------------------------------------------------------------
CREATE TABLE consumer_address (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '地址主键',
  user_id BIGINT NOT NULL COMMENT '所属消费者 sys_user.id',
  receiver_name VARCHAR(50) NOT NULL COMMENT '收货人',
  phone VARCHAR(20) NOT NULL COMMENT '收货电话',
  address_detail VARCHAR(255) NOT NULL COMMENT '收货地址描述（楼栋/门牌）',
  x DECIMAL(8,2) NOT NULL COMMENT '归一化坐标 x（0–1000）',
  y DECIMAL(8,2) NOT NULL COMMENT '归一化坐标 y（0–1000）',
  is_default TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否默认地址：1 是，0 否',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_address_user (user_id),
  CONSTRAINT fk_address_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
  CONSTRAINT chk_address_x CHECK (x >= 0 AND x <= 1000),
  CONSTRAINT chk_address_y CHECK (y >= 0 AND y <= 1000),
  CONSTRAINT chk_address_default CHECK (is_default IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '消费者收货地址';

-- ---------------------------------------------------------------------
-- 3. 商家/入驻申请：一个用户只能有一个商家档案；审核通过后进入经营状态。
-- ---------------------------------------------------------------------
CREATE TABLE merchant (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '商家主键',
  owner_user_id BIGINT NOT NULL COMMENT '店主 sys_user.id',
  shop_name VARCHAR(80) NOT NULL COMMENT '店铺名称（唯一）',
  contact_name VARCHAR(50) NOT NULL COMMENT '联系人',
  contact_phone VARCHAR(20) NOT NULL COMMENT '联系电话',
  description VARCHAR(255) NOT NULL DEFAULT '' COMMENT '店铺简介',
  address_detail VARCHAR(255) NOT NULL COMMENT '档口/取餐地址',
  pickup_x DECIMAL(8,2) NOT NULL COMMENT '取餐点归一化坐标 x（0–1000）',
  pickup_y DECIMAL(8,2) NOT NULL COMMENT '取餐点归一化坐标 y（0–1000）',
  business_hours VARCHAR(80) NOT NULL DEFAULT '' COMMENT '营业时间（展示文案）',
  logo_url VARCHAR(255) NULL COMMENT '店铺占位 Logo 地址',
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '审核状态：PENDING/APPROVED/REJECTED',
  audit_remark VARCHAR(255) NULL COMMENT '审核意见（驳回必填）',
  audited_by BIGINT NULL COMMENT '审核管理员 sys_user.id',
  audited_at DATETIME NULL COMMENT '审核时间',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_merchant_owner (owner_user_id),
  UNIQUE KEY uk_merchant_shop (shop_name),
  KEY idx_merchant_status (status),
  CONSTRAINT fk_merchant_owner FOREIGN KEY (owner_user_id) REFERENCES sys_user (id),
  CONSTRAINT fk_merchant_auditor FOREIGN KEY (audited_by) REFERENCES sys_user (id),
  CONSTRAINT chk_merchant_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT chk_merchant_pickup_x CHECK (pickup_x >= 0 AND pickup_x <= 1000),
  CONSTRAINT chk_merchant_pickup_y CHECK (pickup_y >= 0 AND pickup_y <= 1000)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '商家档案与入驻审核';

-- ---------------------------------------------------------------------
-- 4. 菜品分类与菜品：公开菜单只暴露 APPROVED 商家 + APPROVED+ON_SALE 菜品。
-- ---------------------------------------------------------------------
CREATE TABLE dish_category (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '分类主键',
  merchant_id BIGINT NOT NULL COMMENT '所属商家',
  name VARCHAR(30) NOT NULL COMMENT '分类名',
  sort_order INT NOT NULL DEFAULT 0 COMMENT '排序值，升序',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_category_merchant_name (merchant_id, name),
  CONSTRAINT fk_category_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '商家菜品分类';

CREATE TABLE dish (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '菜品主键',
  merchant_id BIGINT NOT NULL COMMENT '所属商家',
  category_id BIGINT NOT NULL COMMENT '所属分类',
  name VARCHAR(60) NOT NULL COMMENT '菜品名称',
  description VARCHAR(255) NOT NULL DEFAULT '' COMMENT '描述',
  price DECIMAL(10,2) NOT NULL COMMENT '单价（元）',
  weight_grams INT NOT NULL COMMENT '单份重量（g），用于派单载重',
  image_url VARCHAR(255) NULL COMMENT '本地静态占位图路径',
  status VARCHAR(20) NOT NULL DEFAULT 'OFF_SALE' COMMENT '上下架：ON_SALE/OFF_SALE',
  audit_status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '审核：PENDING/APPROVED/REJECTED',
  audit_remark VARCHAR(255) NULL COMMENT '审核意见',
  sales_count INT NOT NULL DEFAULT 0 COMMENT '历史销量（演示统计）',
  deleted TINYINT(1) NOT NULL DEFAULT 0 COMMENT '软删除：1 已删除，保留历史快照',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_dish_merchant (merchant_id),
  KEY idx_dish_category (category_id),
  KEY idx_dish_public (merchant_id, deleted, audit_status, status),
  CONSTRAINT fk_dish_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
  CONSTRAINT fk_dish_category FOREIGN KEY (category_id) REFERENCES dish_category (id),
  CONSTRAINT chk_dish_status CHECK (status IN ('ON_SALE', 'OFF_SALE')),
  CONSTRAINT chk_dish_audit CHECK (audit_status IN ('PENDING', 'APPROVED', 'REJECTED')),
  CONSTRAINT chk_dish_price CHECK (price > 0),
  CONSTRAINT chk_dish_weight CHECK (weight_grams > 0 AND weight_grams <= 10000),
  CONSTRAINT chk_dish_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '菜品';

-- ---------------------------------------------------------------------
-- 5. 机巢与无人机：无人机运行态仅由派单/状态机更新。
-- ---------------------------------------------------------------------
CREATE TABLE drone_nest (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '机巢主键',
  code VARCHAR(30) NOT NULL COMMENT '机巢编号（唯一）',
  name VARCHAR(50) NOT NULL COMMENT '机巢名称（唯一）',
  location_name VARCHAR(100) NOT NULL COMMENT '所在位置说明',
  x DECIMAL(8,2) NOT NULL COMMENT '归一化坐标 x（0–1000）',
  y DECIMAL(8,2) NOT NULL COMMENT '归一化坐标 y（0–1000）',
  capacity INT NOT NULL DEFAULT 4 COMMENT '可容纳无人机数量',
  status VARCHAR(20) NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED/DISABLED',
  remark VARCHAR(255) NULL COMMENT '备注',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_nest_code (code),
  UNIQUE KEY uk_nest_name (name),
  KEY idx_nest_status (status),
  CONSTRAINT chk_nest_status CHECK (status IN ('ENABLED', 'DISABLED')),
  CONSTRAINT chk_nest_x CHECK (x >= 0 AND x <= 1000),
  CONSTRAINT chk_nest_y CHECK (y >= 0 AND y <= 1000),
  CONSTRAINT chk_nest_capacity CHECK (capacity >= 1 AND capacity <= 20)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '无人机机巢';

CREATE TABLE drone (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '无人机主键',
  code VARCHAR(30) NOT NULL COMMENT '无人机编号（唯一）',
  model VARCHAR(50) NOT NULL COMMENT '型号',
  nest_id BIGINT NOT NULL COMMENT '所属机巢',
  max_payload_grams INT NOT NULL COMMENT '最大载重（g）',
  rated_endurance_minutes INT NOT NULL DEFAULT 30 COMMENT '额定续航（分钟，档案参数）',
  energy_per_100_units DECIMAL(5,2) NOT NULL DEFAULT 2.50 COMMENT '额定耗电参数（%/100 坐标单位，档案值；当前派单按配置公式统一估算）',
  battery_percent DECIMAL(5,2) NOT NULL DEFAULT 100.00 COMMENT '当前电量（0–100，运行态）',
  status VARCHAR(20) NOT NULL DEFAULT 'STANDBY' COMMENT '运行状态：STANDBY/LOADING/DELIVERING/LANDING/RETURNING/CHARGING',
  current_load_grams INT NOT NULL DEFAULT 0 COMMENT '当前载重（g，运行态）',
  current_task_id BIGINT NULL COMMENT '当前活跃配送任务 id（逻辑引用，运行态）',
  remark VARCHAR(255) NULL COMMENT '备注',
  version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本（可选使用）',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_drone_code (code),
  KEY idx_drone_nest (nest_id),
  KEY idx_drone_status (status),
  CONSTRAINT fk_drone_nest FOREIGN KEY (nest_id) REFERENCES drone_nest (id),
  CONSTRAINT chk_drone_status CHECK (status IN ('STANDBY', 'LOADING', 'DELIVERING', 'LANDING', 'RETURNING', 'CHARGING')),
  CONSTRAINT chk_drone_payload CHECK (max_payload_grams > 0 AND max_payload_grams <= 50000),
  CONSTRAINT chk_drone_battery CHECK (battery_percent >= 0 AND battery_percent <= 100),
  CONSTRAINT chk_drone_load CHECK (current_load_grams >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '无人机档案与运行态';

-- ---------------------------------------------------------------------
-- 6. 订单：金额/地址/取餐点/菜品名称价格重量均保存快照；金额用 DECIMAL。
-- ---------------------------------------------------------------------
CREATE TABLE orders (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单主键',
  order_no VARCHAR(40) NOT NULL COMMENT '订单号（唯一）',
  customer_id BIGINT NOT NULL COMMENT '消费者',
  merchant_id BIGINT NOT NULL COMMENT '商家',
  request_id VARCHAR(64) NULL COMMENT '客户端幂等请求号（同一消费者唯一，可空）',
  receiver_name VARCHAR(50) NOT NULL COMMENT '收货人快照',
  receiver_phone VARCHAR(20) NOT NULL COMMENT '收货电话快照',
  receiver_address VARCHAR(255) NOT NULL COMMENT '收货地址快照',
  receiver_x DECIMAL(8,2) NOT NULL COMMENT '收货点坐标 x',
  receiver_y DECIMAL(8,2) NOT NULL COMMENT '收货点坐标 y',
  pickup_name VARCHAR(80) NOT NULL COMMENT '取餐点名/店铺名快照',
  pickup_address VARCHAR(255) NOT NULL COMMENT '取餐地址快照',
  pickup_x DECIMAL(8,2) NOT NULL COMMENT '取餐点坐标 x',
  pickup_y DECIMAL(8,2) NOT NULL COMMENT '取餐点坐标 y',
  product_amount DECIMAL(10,2) NOT NULL COMMENT '商品金额（服务端重算）',
  delivery_fee DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '配送费（演示为 0）',
  total_amount DECIMAL(10,2) NOT NULL COMMENT '订单总额 = 商品金额 + 配送费',
  total_weight_grams INT NOT NULL COMMENT '订单总重量（g），用于载重判定',
  remark VARCHAR(255) NULL COMMENT '消费者备注',
  status VARCHAR(20) NOT NULL DEFAULT 'WAIT_ACCEPT' COMMENT '订单状态',
  pay_status VARCHAR(20) NOT NULL DEFAULT 'SIMULATED_PAID' COMMENT '模拟支付状态',
  payment_no VARCHAR(40) NULL COMMENT '模拟支付流水号',
  paid_at DATETIME NULL COMMENT '模拟支付时间',
  refund_no VARCHAR(40) NULL COMMENT '模拟退款编号（拒单/取消/异常关闭）',
  cancel_reason VARCHAR(255) NULL COMMENT '取消/拒单/异常关闭原因',
  exception_reason VARCHAR(255) NULL COMMENT '当前异常原因',
  exception_recoverable TINYINT(1) NOT NULL DEFAULT 0 COMMENT '异常是否可恢复待派：1 可，0 不可',
  accepted_at DATETIME NULL COMMENT '商家接单时间',
  ready_at DATETIME NULL COMMENT '商家出餐时间',
  assigned_at DATETIME NULL COMMENT '派单成功时间',
  delivering_at DATETIME NULL COMMENT '起飞/开始配送时间',
  delivered_at DATETIME NULL COMMENT '送达时间',
  completed_at DATETIME NULL COMMENT '用户确认完成时间',
  cancelled_at DATETIME NULL COMMENT '取消/拒单/异常关闭时间',
  exception_at DATETIME NULL COMMENT '异常登记时间',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下单时间',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no),
  UNIQUE KEY uk_order_customer_request (customer_id, request_id),
  KEY idx_order_customer (customer_id, created_at),
  KEY idx_order_merchant (merchant_id, status, created_at),
  KEY idx_order_status (status, created_at),
  KEY idx_order_created (created_at),
  CONSTRAINT fk_order_customer FOREIGN KEY (customer_id) REFERENCES sys_user (id),
  CONSTRAINT fk_order_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
  CONSTRAINT chk_order_status CHECK (status IN ('WAIT_ACCEPT', 'ACCEPTED', 'READY', 'ASSIGNED', 'DELIVERING', 'DELIVERED', 'COMPLETED', 'CANCELLED', 'EXCEPTION')),
  CONSTRAINT chk_order_pay CHECK (pay_status IN ('SIMULATED_PAID')),
  CONSTRAINT chk_order_amount CHECK (product_amount >= 0 AND delivery_fee >= 0 AND total_amount >= 0),
  CONSTRAINT chk_order_weight CHECK (total_weight_grams > 0),
  CONSTRAINT chk_order_recoverable CHECK (exception_recoverable IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '订单主表（含快照和状态时间戳）';

CREATE TABLE order_item (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '明细主键',
  order_id BIGINT NOT NULL COMMENT '订单 id',
  dish_id BIGINT NOT NULL COMMENT '菜品 id（快照仍保留名称/价格/重量）',
  dish_name VARCHAR(60) NOT NULL COMMENT '菜品名称快照',
  dish_image VARCHAR(255) NULL COMMENT '菜品图片快照',
  unit_price DECIMAL(10,2) NOT NULL COMMENT '下单单价快照',
  quantity INT NOT NULL COMMENT '数量',
  weight_grams INT NOT NULL COMMENT '单份重量快照（g）',
  subtotal DECIMAL(10,2) NOT NULL COMMENT '小计 = 单价 × 数量',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_item_order (order_id),
  KEY idx_item_dish (dish_id),
  CONSTRAINT fk_item_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE CASCADE,
  CONSTRAINT fk_item_dish FOREIGN KEY (dish_id) REFERENCES dish (id),
  CONSTRAINT chk_item_qty CHECK (quantity >= 1 AND quantity <= 99),
  CONSTRAINT chk_item_price CHECK (unit_price > 0),
  CONSTRAINT chk_item_weight CHECK (weight_grams > 0),
  CONSTRAINT chk_item_subtotal CHECK (subtotal >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '订单明细（名称/价格/重量快照）';

-- ---------------------------------------------------------------------
-- 7. 配送任务：一次派单生成一条，一单一任务；active_order_id 唯一索引
--    在数据库层保证同一订单最多一个活跃任务（历史取消/完成记录可多条）。
-- ---------------------------------------------------------------------
CREATE TABLE delivery_task (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '任务主键',
  task_no VARCHAR(40) NOT NULL COMMENT '任务号（唯一）',
  order_id BIGINT NOT NULL COMMENT '关联订单',
  drone_id BIGINT NOT NULL COMMENT '执行无人机',
  nest_id BIGINT NOT NULL COMMENT '起飞机巢',
  status VARCHAR(20) NOT NULL DEFAULT 'LOADING' COMMENT '任务状态：LOADING/DELIVERING/LANDING/RETURNING/CHARGING/COMPLETED/CANCELLED/EXCEPTION',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '派单/创建时间',
  started_at DATETIME NULL COMMENT '起飞时间',
  delivered_at DATETIME NULL COMMENT '送达时间',
  returned_at DATETIME NULL COMMENT '返航到达/开始充电时间',
  completed_at DATETIME NULL COMMENT '充电完成/任务结束时间',
  cancelled_at DATETIME NULL COMMENT '任务取消时间',
  cancel_reason VARCHAR(255) NULL COMMENT '任务取消原因',
  exception_reason VARCHAR(255) NULL COMMENT '任务异常原因',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  active_order_id BIGINT GENERATED ALWAYS AS (
    CASE WHEN status IN ('LOADING', 'DELIVERING', 'LANDING', 'RETURNING', 'CHARGING') THEN order_id ELSE NULL END
  ) STORED COMMENT '活跃任务订单 id（生成列，仅用于唯一约束）',
  PRIMARY KEY (id),
  UNIQUE KEY uk_task_no (task_no),
  UNIQUE KEY uk_task_active_order (active_order_id),
  KEY idx_task_order (order_id),
  KEY idx_task_drone (drone_id, status),
  KEY idx_task_nest (nest_id),
  CONSTRAINT fk_task_order FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT fk_task_drone FOREIGN KEY (drone_id) REFERENCES drone (id),
  CONSTRAINT fk_task_nest FOREIGN KEY (nest_id) REFERENCES drone_nest (id),
  CONSTRAINT chk_task_status CHECK (status IN ('LOADING', 'DELIVERING', 'LANDING', 'RETURNING', 'CHARGING', 'COMPLETED', 'CANCELLED', 'EXCEPTION'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '配送任务（订单、无人机与机巢关联）';

-- ---------------------------------------------------------------------
-- 8. 轨迹点：只保存“已走过”的轨迹；完整计划路线由坐标按算法重建（16 点）。
-- ---------------------------------------------------------------------
CREATE TABLE trace_point (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '轨迹点主键',
  order_id BIGINT NOT NULL COMMENT '订单 id（便于按订单查询）',
  task_id BIGINT NOT NULL COMMENT '配送任务 id',
  drone_id BIGINT NOT NULL COMMENT '无人机 id',
  seq INT NOT NULL COMMENT '任务内顺序号（从 1 递增）',
  x DECIMAL(8,2) NOT NULL COMMENT '归一化 x（0–1000）',
  y DECIMAL(8,2) NOT NULL COMMENT '归一化 y（0–1000）',
  point_type VARCHAR(20) NOT NULL DEFAULT 'WAYPOINT' COMMENT '点类型：NEST/PICKUP/DELIVERY/WAYPOINT',
  label VARCHAR(50) NULL COMMENT '展示标签',
  recorded_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_trace_task_seq (task_id, seq),
  KEY idx_trace_order (order_id, seq),
  CONSTRAINT fk_trace_order FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT fk_trace_task FOREIGN KEY (task_id) REFERENCES delivery_task (id) ON DELETE CASCADE,
  CONSTRAINT fk_trace_drone FOREIGN KEY (drone_id) REFERENCES drone (id),
  CONSTRAINT chk_trace_seq CHECK (seq >= 1),
  CONSTRAINT chk_trace_x CHECK (x >= 0 AND x <= 1000),
  CONSTRAINT chk_trace_y CHECK (y >= 0 AND y <= 1000)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '模拟轨迹点（已走轨迹）';

-- ---------------------------------------------------------------------
-- 9. 评价：一个订单仅可评价一次；评分 1–5；标签 CSV 存储、VO 返回数组。
-- ---------------------------------------------------------------------
CREATE TABLE review (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '评价主键',
  order_id BIGINT NOT NULL COMMENT '订单 id（唯一）',
  user_id BIGINT NOT NULL COMMENT '评价消费者',
  merchant_id BIGINT NOT NULL COMMENT '被评价商家',
  rating TINYINT NOT NULL COMMENT '评分 1–5',
  content VARCHAR(500) NULL COMMENT '文字评价',
  tags VARCHAR(255) NULL COMMENT '标签 CSV（最多 5 个，每个 ≤20 字）',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_review_order (order_id),
  KEY idx_review_merchant (merchant_id, created_at),
  KEY idx_review_user (user_id),
  CONSTRAINT fk_review_order FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT fk_review_user FOREIGN KEY (user_id) REFERENCES sys_user (id),
  CONSTRAINT fk_review_merchant FOREIGN KEY (merchant_id) REFERENCES merchant (id),
  CONSTRAINT chk_review_rating CHECK (rating >= 1 AND rating <= 5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '订单评价';

-- ---------------------------------------------------------------------
-- 10. 配送异常记录：登记 -> OPEN；关闭 -> CLOSED；恢复待派 -> REOPENED。
-- ---------------------------------------------------------------------
CREATE TABLE delivery_exception (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '异常记录主键',
  order_id BIGINT NOT NULL COMMENT '订单 id',
  task_id BIGINT NULL COMMENT '关联配送任务（无任务可空）',
  drone_id BIGINT NULL COMMENT '关联无人机（可空）',
  stage VARCHAR(20) NOT NULL COMMENT '登记时订单原状态：READY/ASSIGNED/DELIVERING',
  reason VARCHAR(255) NOT NULL COMMENT '异常原因',
  recoverable TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否可恢复为待派单',
  status VARCHAR(20) NOT NULL DEFAULT 'OPEN' COMMENT '处理状态：OPEN/CLOSED/REOPENED',
  resolution VARCHAR(255) NULL COMMENT '处理说明',
  resolved_by BIGINT NULL COMMENT '处理管理员',
  resolved_at DATETIME NULL COMMENT '处理时间',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_exception_order (order_id, status),
  KEY idx_exception_task (task_id),
  CONSTRAINT fk_exception_order FOREIGN KEY (order_id) REFERENCES orders (id),
  CONSTRAINT fk_exception_task FOREIGN KEY (task_id) REFERENCES delivery_task (id),
  CONSTRAINT fk_exception_drone FOREIGN KEY (drone_id) REFERENCES drone (id),
  CONSTRAINT fk_exception_user FOREIGN KEY (resolved_by) REFERENCES sys_user (id),
  CONSTRAINT chk_exception_status CHECK (status IN ('OPEN', 'CLOSED', 'REOPENED')),
  CONSTRAINT chk_exception_stage CHECK (stage IN ('READY', 'ASSIGNED', 'DELIVERING')),
  CONSTRAINT chk_exception_recoverable CHECK (recoverable IN (0, 1))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '配送异常记录';

-- ---------------------------------------------------------------------
-- 11. 统一状态流转审计日志：ORDER / DRONE / TASK 三类资源。
-- ---------------------------------------------------------------------
CREATE TABLE status_transition_log (
  id BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志主键',
  resource_type VARCHAR(10) NOT NULL COMMENT '资源类型：ORDER/DRONE/TASK',
  resource_id BIGINT NOT NULL COMMENT '资源 id',
  order_id BIGINT NULL COMMENT '相关订单 id（便于时间线查询）',
  from_status VARCHAR(20) NULL COMMENT '迁移前状态（创建可空）',
  to_status VARCHAR(20) NOT NULL COMMENT '迁移后状态',
  event VARCHAR(40) NOT NULL COMMENT '事件：ORDER_CREATED/ORDER_ACCEPTED/…',
  operator_id BIGINT NULL COMMENT '操作人（系统事件可空）',
  operator_role VARCHAR(20) NULL COMMENT '操作角色：CUSTOMER/MERCHANT/ADMIN/SYSTEM',
  remark VARCHAR(255) NULL COMMENT '备注/原因',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (id),
  KEY idx_log_order (order_id, created_at),
  KEY idx_log_resource (resource_type, resource_id, created_at),
  KEY idx_log_created (created_at),
  CONSTRAINT chk_log_resource CHECK (resource_type IN ('ORDER', 'DRONE', 'TASK'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '状态流转/异常审计日志';

-- ---------------------------------------------------------------------
-- 设计说明：
-- 1. 外键策略：核心关系使用 InnoDB 外键保证引用完整；软删除菜品、历史订单快照
--    不受菜单变更影响。drone.current_task_id 为逻辑引用，由状态服务维护，避免与
--    delivery_task 形成循环外键；drone.current_task_id 不作为外键约束。
-- 2. 并发：派单通过订单 READY→ASSIGNED、无人机 STANDBY→LOADING 的条件更新 +
--    active_order_id 生成列唯一索引 + 事务兜底；Redis 锁仅降低竞争，不替代数据库。
-- 3. 时间字段均为 Asia/Shanghai 业务时间，默认值由应用或数据库 CURRENT_TIMESTAMP 写入；
--    生产数据库需设置 default-time-zone=+08:00（或连接串 serverTimezone=Asia/Shanghai）。
-- 4. 主要索引对应查询：idx_order_customer（消费者列表）、idx_order_merchant（商家工作台）、
--    idx_order_status（调度/看板）、idx_task_drone（机队当前任务）、idx_trace_order（追踪）、
--    idx_review_merchant（商家评分聚合）、idx_exception_order（异常状态查询）。
-- ---------------------------------------------------------------------
