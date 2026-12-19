-- ============================================================
-- Lion LangChain4j Agent 初始化脚本(MySQL 8.x)
-- 执行方式: mysql -u root -p < init.sql 或使用 Navicat 等工具执行
-- 注意: 必须以 UTF-8 编码保存本文件; SET NAMES 防止脚本内中文
--       (如默认昵称)按错误的客户端字符集写入变成乱码
-- ============================================================

SET NAMES utf8mb4;

CREATE DATABASE IF NOT EXISTS `lion_agent_4j`
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE `lion_agent_4j`;

-- 用户表
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE IF NOT EXISTS `sys_user` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`    VARCHAR(64)  NOT NULL COMMENT '用户名',
    `password`    VARCHAR(128) NOT NULL COMMENT '密码(BCrypt 密文; 若写入明文, 后端启动时自动升级加密)',
    `nickname`    VARCHAR(64)  DEFAULT '' COMMENT '昵称',
    `avatar`      VARCHAR(255) DEFAULT '' COMMENT '头像',
    `status`      TINYINT      NOT NULL DEFAULT 1 COMMENT '状态: 1 启用 / 0 禁用',
    `role`        VARCHAR(20)  NOT NULL DEFAULT 'user' COMMENT '角色: admin 超级管理员 / user 普通用户',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='系统用户表';

-- 默认账号: admin / 123456 (密码以明文写入, 后端启动时由 PasswordMigrationRunner 自动加密为 BCrypt)
INSERT INTO `sys_user` (`username`, `password`, `nickname`, `role`)
SELECT 'admin', '123456', '管理员', 'admin'
WHERE NOT EXISTS (SELECT 1 FROM `sys_user` WHERE `username` = 'admin');

-- 历史遗留: 旧版"每个会话一行"的记忆表已废弃, 若曾执行过旧脚本先删掉
DROP TABLE IF EXISTS `chat_memory`;

-- 会话表(一个用户可建多个会话; 对应 chat_message.memory_id 形如 chat:{userId}:{conversationId})
-- 说明: 若为旧库(已建 chat_message), 只需执行本段新增该表即可, chat_message 无需改动
-- biz_type: 业务类型, chat=通用对话助手, ops=智能运维助手; 两类会话列表互相隔离
DROP TABLE IF EXISTS `chat_conversation`;
CREATE TABLE IF NOT EXISTS `chat_conversation` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '会话id',
    `user_id`     BIGINT       NOT NULL COMMENT '所属用户id',
    `title`       VARCHAR(128) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
    `biz_type`    VARCHAR(16)  NOT NULL DEFAULT 'chat' COMMENT '业务类型: chat=通用对话, ops=智能运维',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_user_biz` (`user_id`, `biz_type`, `update_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='会话表';

-- ★ 存量库升级(已建 chat_conversation 的环境执行一次, 新库用上面的 CREATE TABLE 即可):
-- ALTER TABLE `chat_conversation`
--     ADD COLUMN `biz_type` VARCHAR(16) NOT NULL DEFAULT 'chat' COMMENT '业务类型: chat=通用对话, ops=智能运维' AFTER `title`,
--     DROP INDEX `idx_user`,
--     ADD INDEX `idx_user_biz` (`user_id`, `biz_type`, `update_time`);

-- 对话消息明细表(每条消息一行, 便于按用户/角色查询历史对话)
CREATE TABLE IF NOT EXISTS `chat_message` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键(自增, 决定消息顺序)',
    `memory_id`    VARCHAR(128) NOT NULL COMMENT '会话记忆id(如 chat:1)',
    `user_id`      BIGINT       NULL COMMENT '用户id(冗余自 memory_id, 便于按用户查历史)',
    `role`         VARCHAR(16)  NOT NULL COMMENT '消息角色: system/user/assistant/tool',
    `content`      TEXT         NULL COMMENT '消息文本(展示用; 纯工具调用等可能为空)',
    `biz_id`       VARCHAR(64)  NULL COMMENT '业务追踪id(一次提问一个, 与 llm_call_log.biz_id 关联; system消息与无上下文写入的为NULL)',
    `message_json` LONGTEXT     NOT NULL COMMENT 'LangChain4j 消息完整 JSON(用于还原消息对象)',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_memory` (`memory_id`, `id`),
    KEY `idx_user` (`user_id`, `id`),
    KEY `idx_biz` (`biz_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='对话消息明细表';

-- LLM 调用审计日志表(可观测性): LoggingChatModelListener 异步写入, 前端"LLM 调用日志"页面展示。
-- 与 chat_message 职责分离: chat_message 是对话记忆(message_json 会还原进 prompt),
-- 本表是调用审计(模型/Token/耗时/成败), 不存消息内容, 按 biz_id/memory_id 关联 chat_message
CREATE TABLE IF NOT EXISTS `llm_call_log` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `biz_id`         VARCHAR(64)  NULL COMMENT '业务追踪id(一次用户提问一个UUID, 串起多轮工具调用)',
    `memory_id`      VARCHAR(128) NULL COMMENT '会话记忆id(形如 chat:1:2); 非对话链路调用为空',
    `user_id`        BIGINT       NULL COMMENT '用户id(冗余自 memory_id, 便于按用户查询)',
    `model`          VARCHAR(64)  NULL COMMENT '模型名',
    `input_tokens`   INT          DEFAULT 0 COMMENT '输入 token 数',
    `output_tokens`  INT          DEFAULT 0 COMMENT '输出 token 数',
    `total_tokens`   INT          DEFAULT 0 COMMENT '总 token 数',
    `finish_reason`  VARCHAR(32)  NULL COMMENT '结束原因: STOP/TOOL_EXECUTION/LENGTH 等',
    `duration_ms`    BIGINT       NULL COMMENT '本次模型调用耗时(毫秒)',
    `success`        TINYINT      DEFAULT 1 COMMENT '是否成功(0=失败)',
    `error_message`  VARCHAR(512) NULL COMMENT '失败原因(仅失败记录)',
    `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '落库时间',
    PRIMARY KEY (`id`),
    KEY `idx_biz` (`biz_id`),
    KEY `idx_user` (`user_id`, `create_time`),
    KEY `idx_create` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='LLM调用审计日志表';

-- 知识库集合(库)表: 文档逻辑分组(单层平铺不嵌套); collection_id=0 为「默认知识库」虚拟库不占本表记录;
-- 删除库时库内文档自动回落默认库(向量/片段零改动, 检索隔离走 docId 过滤不依赖库元数据);
-- 库表携带默认切分配置: 解析弹窗预填库级策略(不同库可有不同解析习惯)
DROP TABLE IF EXISTS `rag_collection`;
CREATE TABLE IF NOT EXISTS `rag_collection` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`             VARCHAR(64)  NOT NULL COMMENT '库名(唯一)',
    `description`      VARCHAR(255) NULL COMMENT '库描述',
    `sort_order`       INT          NOT NULL DEFAULT 0 COMMENT '面板展示排序(小在前)',
    `splitter_type`    VARCHAR(32)  NULL COMMENT '库级默认切分方式(解析弹窗预填, NULL=用全局默认)',
    `segment_size`     INT          NULL COMMENT '库级默认片段大小(字符)',
    `overlap_size`     INT          NULL COMMENT '库级默认相邻片段重叠(字符)',
    `splitter_pattern` VARCHAR(255) NULL COMMENT '库级默认正则(仅 REGEX 方式)',
    `owner`            VARCHAR(64)  NULL COMMENT '创建人(权限扩展预留, 先记录不鉴权)',
    `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_name` (`name`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='RAG 知识库集合(库)表';

-- 存量库升级(本功能上线前已建库的环境手动执行一次, 新库用上面的 CREATE TABLE 即可):
-- CREATE TABLE IF NOT EXISTS `rag_collection` (...同上...);
-- ALTER TABLE `rag_document`
--     ADD COLUMN `collection_id` BIGINT NOT NULL DEFAULT 0 COMMENT '所属知识库 id(0=默认知识库)' AFTER `file_hash`,
--     ADD INDEX `idx_collection` (`collection_id`);

-- 知识库文档元信息表(RAG 追加式入库后记录每个文档; 文档主键 id 同时作为向量片段的 docId 元数据,
-- 用于前端文件列表展示/按文件删除向量)
DROP TABLE IF EXISTS `rag_document`;
CREATE TABLE IF NOT EXISTS `rag_document` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键(同时作为向量片段 docId 元数据)',
    `file_name`     VARCHAR(255) NOT NULL COMMENT '文件名(带扩展名)',
    `file_size`     BIGINT       NOT NULL DEFAULT 0 COMMENT '文件大小(字节)',
    `file_type`     VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '文件类型(扩展名小写, 如 pdf/txt/md/docx/xlsx/pptx)',
    `file_hash`     VARCHAR(64)  NULL COMMENT '文件内容 SHA-256(hex): 上传时计算用于重复检测',
    `collection_id` BIGINT       NOT NULL DEFAULT 0 COMMENT '所属知识库 id(rag_collection.id; 0=默认知识库虚拟库)',
    `upload_by`     VARCHAR(64)  NULL COMMENT '上传人(登录昵称)',
    `update_by`     VARCHAR(64)  NULL COMMENT '最近操作人(上传/触发解析的登录昵称)',
    `version_no`    INT          NOT NULL DEFAULT 1 COMMENT '当前版本号(首次上传=1, 同名覆盖更新递增)',
    -- 切分参数: 上传时为空(尚未选定), 解析时由用户所选方案写入; 不给默认值, 避免待解析文档显示"假参数"
    `splitter_type` VARCHAR(32)  DEFAULT NULL COMMENT '切分方式: recursive/paragraph/sentence/line/word/character/regex; NULL=未解析时未指定',
    `segment_size`  INT          DEFAULT NULL COMMENT '切分块大小(字符), NULL=未指定',
    `overlap_size`  INT          DEFAULT NULL COMMENT '相邻块重叠(字符), NULL=未指定',
    `splitter_pattern` VARCHAR(255) DEFAULT NULL COMMENT '正则切分的正则(仅 regex 方式有值)',
    `file_path`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '原始文件对象Key(local=相对路径如 upload/1_demo.pdf; minio=对象Key如 rag/2026/11/1_demo.pdf)',
    `storage_type`  VARCHAR(16)  NOT NULL DEFAULT 'local' COMMENT '存储方式: local 本地磁盘 / minio 对象存储',
    `segment_count` INT          NOT NULL DEFAULT 0 COMMENT '入库片段数(向量条数)',
    `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '解析状态: 0 待解析 / 1 已解析 / 2 解析中 / 3 解析失败',
    `progress`      TINYINT      NOT NULL DEFAULT 0 COMMENT '解析进度(0-100, 仅解析中有意义)',
    `error_msg`     VARCHAR(500) NULL COMMENT '最近一次解析失败的错误原因(成功为空)',
    `retry_count`   INT          NOT NULL DEFAULT 0 COMMENT '累计解析触发次数(含失败)',
    `parse_time`    DATETIME     NULL COMMENT '最近一次解析完成时间',
    `parse_duration_ms` BIGINT NULL COMMENT '最近一次解析耗时(毫秒, 触发到收尾)',
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_create_time` (`create_time`),
    KEY `idx_file_hash` (`file_hash`),
    KEY `idx_collection` (`collection_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='RAG 知识库文档表';

-- ★ 存量库升级(本功能上线前已建库的环境手动执行一次, 新库用上面的 CREATE TABLE 即可):
-- ALTER TABLE `rag_document`
--     ADD COLUMN `file_hash` VARCHAR(64) NULL COMMENT '文件内容 SHA-256(hex): 重复检测用' AFTER `file_type`,
--     ADD COLUMN `upload_by` VARCHAR(64) NULL COMMENT '上传人(登录昵称)' AFTER `file_hash`,
--     ADD COLUMN `update_by` VARCHAR(64) NULL COMMENT '最近操作人' AFTER `upload_by`,
--     ADD COLUMN `version_no` INT NOT NULL DEFAULT 1 COMMENT '当前版本号' AFTER `update_by`,
--     ADD COLUMN `parse_duration_ms` BIGINT NULL COMMENT '最近一次解析耗时(毫秒)' AFTER `parse_time`,
--     ADD INDEX `idx_file_hash` (`file_hash`);

-- 文档历史版本表(同名文档改内容后重新上传 → 旧版本归档, 可查看/下载原文; 向量以最新版本为准)
DROP TABLE IF EXISTS `rag_document_version`;
CREATE TABLE IF NOT EXISTS `rag_document_version` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `doc_id`        BIGINT       NOT NULL COMMENT '所属文档 id(rag_document.id)',
    `version_no`    INT          NOT NULL COMMENT '版本号(被替换时的 rag_document.version_no)',
    `file_name`     VARCHAR(255) NOT NULL COMMENT '原始文件名',
    `file_size`     BIGINT       NOT NULL DEFAULT 0 COMMENT '文件大小(字节)',
    `file_hash`     VARCHAR(64)  NULL COMMENT '该版本内容 SHA-256(hex)',
    `file_path`     VARCHAR(512) NOT NULL COMMENT '归档副本对象Key(独立文件名, 不被新版本覆写)',
    `storage_type`  VARCHAR(16)  NOT NULL DEFAULT 'local' COMMENT '归档副本存储方式: local / minio',
    `segment_count` INT          NOT NULL DEFAULT 0 COMMENT '该版本入库片段数',
    `splitter_type` VARCHAR(32)  NULL COMMENT '该版本切分方式',
    `segment_size`  INT          NULL COMMENT '切分块大小(字符)',
    `overlap_size`  INT          NULL COMMENT '相邻块重叠(字符)',
    `splitter_pattern` VARCHAR(255) NULL COMMENT '正则切分的正则',
    `parse_time`    DATETIME     NULL COMMENT '该版本最近一次解析完成时间',
    `upload_by`     VARCHAR(64)  NULL COMMENT '该版本上传人',
    `archived_by`   VARCHAR(64)  NULL COMMENT '归档操作人(触发覆盖更新的登录昵称)',
    `archived_time` DATETIME     NULL COMMENT '归档时间(= 覆盖更新时间)',
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '该版本原始上传时间',
    PRIMARY KEY (`id`),
    KEY `idx_doc_version` (`doc_id`, `version_no`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='RAG 文档历史版本表';

-- 知识库片段表(混合检索的 BM25 关键词路数据源 + 后续分段预览打底):
-- 解析成功后与 Milvus 向量同步落库(同一批片段, 以最后成功解析的一次为准),
-- BM25 打分在应用内存完成(学习项目规模足够; 生产规模化换 ES/Milvus sparse, 表结构可复用)
DROP TABLE IF EXISTS `rag_segment`;
CREATE TABLE IF NOT EXISTS `rag_segment` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `doc_id`      BIGINT       NOT NULL COMMENT '所属文档 id(rag_document.id)',
    `seq`         INT          NOT NULL COMMENT '片段序号(文档内从 0 递增)',
    `page`        INT          NULL COMMENT 'PDF 页码(1 起; txt/md 等文本类为空)',
    `element_type` VARCHAR(16) NOT NULL DEFAULT 'text' COMMENT '元素类型: title/paragraph/table/list/text',
    `section_path` VARCHAR(255) NULL COMMENT '章节路径(标题树, 如 "部署要求 > 2.1 服务器要求")',
    -- 表格片段行号(数据行 1 起, 不含每块重复的表头): 拆成多块时展示"第 1~40 行 / 共 1000 行"; 非表格为 NULL
    `row_start`   INT          NULL COMMENT '表格片段起始数据行号',
    `row_end`     INT          NULL COMMENT '表格片段结束数据行号',
    `row_total`   INT          NULL COMMENT '整张表数据行总数',
    `content`     MEDIUMTEXT   NOT NULL COMMENT '片段原文',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_doc_seq` (`doc_id`, `seq`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='RAG 知识库片段表';

-- 文档图片表(解析时提取的内嵌图片留底, 已存 FileStorage):
-- caption 预留给 VLM 看图说话(未实现前 NULL); 重解析先删旧行与存储对象再插新
DROP TABLE IF EXISTS `rag_image`;
CREATE TABLE IF NOT EXISTS `rag_image` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `doc_id`      BIGINT       NOT NULL COMMENT '所属文档 id(rag_document.id)',
    `page`        INT          NULL COMMENT '页码(1 起; 非 PDF 为空)',
    `object_key`  VARCHAR(500) NOT NULL COMMENT 'FileStorage 对象Key(local 相对路径 / minio Key)',
    `file_name`   VARCHAR(255) NULL COMMENT '图片展示文件名',
    `mime`        VARCHAR(32)  NULL COMMENT 'MIME 类型(统一 image/png)',
    `width`       INT          NULL COMMENT '宽(px)',
    `height`      INT          NULL COMMENT '高(px)',
    `caption`     VARCHAR(1000) NULL COMMENT '图片描述(预留 VLM 看图说话)',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
    PRIMARY KEY (`id`),
    KEY `idx_doc` (`doc_id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT ='RAG 文档图片表';

-- =====================================================================================
-- 智能问数(Text-to-SQL)相关表
-- =====================================================================================

-- ---------- 1. 表元数据 ----------
DROP TABLE IF EXISTS `data_schema_table`;
CREATE TABLE IF NOT EXISTS `data_schema_table` (
    `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `table_name`     VARCHAR(128) NOT NULL COMMENT '表名',
    `table_comment`  VARCHAR(512) NOT NULL DEFAULT '' COMMENT '表注释(业务含义)',
    `table_type`     VARCHAR(32)  NOT NULL DEFAULT 'BASE TABLE' COMMENT '表类型',
    `row_count`      BIGINT       NOT NULL DEFAULT 0 COMMENT '估算行数',
    `is_queryable`   TINYINT      NOT NULL DEFAULT 1 COMMENT '是否允许问数查询: 1 允许 / 0 禁止(敏感表)',
    `schema_version` VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '元数据版本(全库刷新批次号)',
    `create_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`    DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_table_name` (`table_name`),
    KEY `idx_queryable` (`is_queryable`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数表元数据';

-- ---------- 2. 字段元数据 ----------
DROP TABLE IF EXISTS `data_schema_column`;
CREATE TABLE IF NOT EXISTS `data_schema_column` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `table_name`      VARCHAR(128) NOT NULL COMMENT '表名',
    `column_name`     VARCHAR(128) NOT NULL COMMENT '字段名',
    `data_type`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '数据类型',
    `column_comment`  VARCHAR(512) NOT NULL DEFAULT '' COMMENT '字段注释(原始)',
    `llm_description` VARCHAR(1024) NOT NULL DEFAULT '' COMMENT 'LLM 增强后的业务含义',
    `is_nullable`     VARCHAR(8)   NOT NULL DEFAULT '' COMMENT '是否可空: YES/NO',
    `column_key`      VARCHAR(8)   NOT NULL DEFAULT '' COMMENT '键类型: PRI/UNI/MUL',
    `is_fk`           TINYINT      NOT NULL DEFAULT 0 COMMENT '是否外键: 1 是',
    `ref_table`       VARCHAR(128) NOT NULL DEFAULT '' COMMENT '外键引用表',
    `ref_column`      VARCHAR(128) NOT NULL DEFAULT '' COMMENT '外键引用字段',
    `value_domain`    VARCHAR(2048) NOT NULL DEFAULT '' COMMENT '值域说明(枚举含义, 如 1=待付款/2=已付款)',
    `sample_values`   VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '采样值(top-N, 逗号分隔)',
    `is_sensitive`    TINYINT      NOT NULL DEFAULT 0 COMMENT '是否敏感字段: 1 是(需脱敏)',
    `schema_version`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '元数据版本',
    `create_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_table_column` (`table_name`, `column_name`),
    KEY `idx_table` (`table_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数字段元数据';

-- ---------- 3. 业务术语词典 ----------
DROP TABLE IF EXISTS `data_term`;
CREATE TABLE IF NOT EXISTS `data_term` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `term`        VARCHAR(128) NOT NULL COMMENT '术语(如 GMV、活跃用户)',
    `aliases`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '同义词(逗号分隔)',
    `definition`  VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '业务定义',
    `table_name`  VARCHAR(128) NOT NULL DEFAULT '' COMMENT '主表',
    `column_name` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '主字段',
    `calc_rule`   VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '计算口径(自然语言)',
    `filter_rule` VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '附加过滤条件(SQL 片段)',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用',
    `create_by`   VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '创建人',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_term` (`term`),
    KEY `idx_enabled` (`enabled`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='业务术语词典';

-- ---------- 4. 问数日志 ----------
DROP TABLE IF EXISTS `data_query_log`;
CREATE TABLE IF NOT EXISTS `data_query_log` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `biz_id`          VARCHAR(64)  NOT NULL COMMENT '本次问数唯一id(UUID, 串起召回/生成/执行各阶段)',
    `user_id`         BIGINT       NOT NULL COMMENT '用户id',
    `question`        TEXT         NOT NULL COMMENT '用户原始问题',
    `intent`          VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '识别出的意图',
    `recalled_tables` VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '召回的表(逗号分隔)',
    `terms_hit`       VARCHAR(512) NOT NULL DEFAULT '' COMMENT '命中的术语(逗号分隔)',
    `generated_sql`   LONGTEXT     NOT NULL COMMENT '生成的 SQL(归一化后)',
    `sql_valid`       TINYINT      NOT NULL DEFAULT 1 COMMENT 'SQL 是否通过校验: 1 通过 / 0 拒绝',
    `reject_reason`   VARCHAR(512) NOT NULL DEFAULT '' COMMENT '拒绝原因',
    `execute_ms`      BIGINT       NOT NULL DEFAULT 0 COMMENT 'SQL 执行耗时(毫秒)',
    `row_count`       INT          NOT NULL DEFAULT 0 COMMENT '返回行数',
    `result_status`   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '结果状态: SUCCESS/EMPTY/TIMEOUT/ERROR',
    `error_message`   VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '错误信息',
    `chart_type`      VARCHAR(16)  NOT NULL DEFAULT '' COMMENT '推断的图表类型',
    `result_snapshot` MEDIUMTEXT   NULL COMMENT '结果快照JSON(脱敏后全量行, 供日志详情回溯)',
    `schema_version`  VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '使用的 schema 版本',
    `create_time`     DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_biz` (`biz_id`),
    KEY `idx_user` (`user_id`, `create_time`),
    KEY `idx_create` (`create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数日志表';

-- ---------- 5. 用户反馈 ----------
DROP TABLE IF EXISTS `data_query_feedback`;
CREATE TABLE IF NOT EXISTS `data_query_feedback` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `biz_id`        VARCHAR(64)  NOT NULL COMMENT '关联 data_query_log.biz_id',
    `user_id`       BIGINT       NOT NULL COMMENT '用户id',
    `rating`        TINYINT      NOT NULL DEFAULT 0 COMMENT '评分: 1 赞 / -1 踩 / 0 未评价',
    `correct_sql`   LONGTEXT     NULL COMMENT '用户纠正后的 SQL',
    `comment`       VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '文字反馈',
    `handle_status` VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT '处理状态: PENDING/HANDLED/IGNORED',
    `create_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_biz` (`biz_id`),
    KEY `idx_user` (`user_id`, `create_time`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数反馈表';

-- ---------- 6. Few-shot 示例库 ----------
DROP TABLE IF EXISTS `data_fewshot`;
CREATE TABLE IF NOT EXISTS `data_fewshot` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `question`    TEXT         NOT NULL COMMENT '标准问题',
    `sql_text`    LONGTEXT     NOT NULL COMMENT '标准 SQL',
    `tables`      VARCHAR(512) NOT NULL DEFAULT '' COMMENT '涉及的表(逗号分隔)',
    `explanation` VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '口径说明',
    `avg_rating`  DECIMAL(3,2) NOT NULL DEFAULT 5.00 COMMENT '平均评分(1~5)',
    `use_count`   INT          NOT NULL DEFAULT 0 COMMENT '被注入 prompt 次数',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_enabled` (`enabled`, `avg_rating` DESC)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数 Few-shot 示例库';

-- ---------- 7. 脱敏规则 ----------
DROP TABLE IF EXISTS `data_mask_rule`;
CREATE TABLE IF NOT EXISTS `data_mask_rule` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `table_name`  VARCHAR(128) NOT NULL COMMENT '表名(* 表示所有表)',
    `column_name` VARCHAR(128) NOT NULL COMMENT '字段名(* 表示所有字段)',
    `mask_type`   VARCHAR(32)  NOT NULL COMMENT '脱敏类型: PHONE/ID_CARD/EMAIL/NAME/BANK_CARD/CUSTOM',
    `expression`  VARCHAR(512) NOT NULL DEFAULT '' COMMENT '自定义脱敏 SQL 表达式(仅 CUSTOM 用)',
    `enabled`     TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用',
    `create_time` DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_enabled` (`enabled`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='问数脱敏规则表';

-- ---------- 8. 问数目标表: 订单表 ----------
DROP TABLE IF EXISTS `biz_order`;
CREATE TABLE IF NOT EXISTS `biz_order` (
    `id`           BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    `order_no`     VARCHAR(32)    NOT NULL COMMENT '订单编号',
    `user_name`    VARCHAR(64)    NOT NULL DEFAULT '' COMMENT '下单用户',
    `phone`        VARCHAR(20)    NOT NULL DEFAULT '' COMMENT '联系电话(演示用, 生产应脱敏)',
    `product_name` VARCHAR(128)   NOT NULL DEFAULT '' COMMENT '商品名称',
    `category`     VARCHAR(32)    NOT NULL DEFAULT '' COMMENT '商品类目',
    `amount`       DECIMAL(10,2)  NOT NULL DEFAULT 0.00 COMMENT '订单金额(元)',
    `quantity`     INT            NOT NULL DEFAULT 1 COMMENT '购买数量',
    `status`       TINYINT        NOT NULL DEFAULT 1 COMMENT '订单状态: 1=待付款 2=已付款 3=已发货 4=已完成 5=已取消',
    `pay_channel`  VARCHAR(16)    NOT NULL DEFAULT '' COMMENT '支付渠道: alipay/wechat/unionpay',
    `city`         VARCHAR(32)    NOT NULL DEFAULT '' COMMENT '下单城市',
    `created_at`   DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '下单时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_order_no` (`order_no`),
    KEY `idx_created_at` (`created_at`),
    KEY `idx_category` (`category`),
    KEY `idx_city` (`city`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='订单表(问数演示目标表)';

-- 订单演示数据(覆盖近 3 个月, 多城市 / 多类目 / 多状态)
INSERT INTO `biz_order`
(`order_no`, `user_name`, `phone`, `product_name`, `category`, `amount`, `quantity`, `status`, `pay_channel`, `city`, `created_at`) VALUES
('NO20260801001', '张伟',   '13800138001', '无线蓝牙耳机',     '数码',   299.00,  1, 4, 'alipay',   '北京', '2026-08-01 10:12:33'),
('NO20260803002', '李娜',   '13900139002', '机械键盘',         '数码',   459.00,  1, 4, 'wechat',   '上海', '2026-08-03 14:22:10'),
('NO20260810003', '王强',   '13700137003', '纯棉T恤',          '服饰',   89.00,   2, 4, 'alipay',   '广州', '2026-08-10 09:05:47'),
('NO20260815004', '赵敏',   '13600136004', '保湿面霜',         '美妆',   199.00,  1, 3, 'wechat',   '深圳', '2026-08-15 16:40:21'),
('NO20260820005', '刘洋',   '13500135005', '跑步鞋',           '服饰',   599.00,  1, 2, 'unionpay', '北京', '2026-08-20 11:31:05'),
('NO20260825006', '陈静',   '13400134006', '智能手表',         '数码',   1299.00, 1, 4, 'alipay',   '杭州', '2026-08-25 20:18:54'),
('NO20260902007', '杨帆',   '13300133007', '咖啡机',           '家电',   899.00,  1, 4, 'wechat',   '上海', '2026-09-02 08:47:19'),
('NO20260905008', '孙丽',   '13200132008', '连衣裙',           '服饰',   259.00,  1, 1, 'alipay',   '广州', '2026-09-05 13:09:36'),
('NO20260910009', '周涛',   '13100131009', '空气净化器',       '家电',   1599.00, 1, 4, 'wechat',   '北京', '2026-09-10 15:52:48'),
('NO20260912010', '吴芳',   '13000130010', '口红套装',         '美妆',   129.00,  3, 4, 'alipay',   '成都', '2026-09-12 10:26:02'),
('NO20260918011', '郑浩',   '13800138011', '平板电脑',         '数码',   3299.00, 1, 3, 'unionpay', '上海', '2026-09-18 18:33:27'),
('NO20260922012', '冯雪',   '13900139012', '保暖内衣',         '服饰',   159.00,  2, 4, 'wechat',   '北京', '2026-09-22 09:14:59'),
('NO20260928013', '蒋华',   '13700137013', '电动牙刷',         '家电',   199.00,  2, 5, 'alipay',   '武汉', '2026-09-28 21:03:44'),
('NO20261001014', '沈燕',   '13600136014', '礼盒装茶叶',       '食品',   368.00,  1, 4, 'wechat',   '杭州', '2026-10-01 12:47:11'),
('NO20261003015', '韩磊',   '13500135015', '移动电源',         '数码',   149.00,  2, 4, 'alipay',   '深圳', '2026-10-03 16:20:38'),
('NO20261006016', '杨柳',   '13400134016', '粉底液',           '美妆',   219.00,  1, 2, 'wechat',   '上海', '2026-10-06 11:55:06'),
('NO20261009017', '朱军',   '13300133017', '双肩包',           '服饰',   329.00,  1, 4, 'unionpay', '北京', '2026-10-09 14:08:52'),
('NO20261012018', '秦琴',   '13200132018', '扫地机器人',       '家电',   2499.00, 1, 4, 'alipay',   '广州', '2026-10-12 19:36:20'),
('NO20261015019', '许文',   '13100131019', '坚果礼盒',         '食品',   188.00,  4, 4, 'wechat',   '成都', '2026-10-15 10:02:17'),
('NO20261018020', '何平',   '13000130020', '游戏手柄',         '数码',   399.00,  1, 3, 'alipay',   '武汉', '2026-10-18 22:44:09'),
('NO20261021021', '罗兰',   '13800138021', '保温杯',           '家居',   99.00,   3, 4, 'wechat',   '北京', '2026-10-21 08:27:43'),
('NO20261024022', '彭博',   '13900139022', '投影仪',           '数码',   2899.00, 1, 4, 'unionpay', '上海', '2026-10-24 15:19:31'),
('NO20261027023', '施婷',   '13700137023', '精华液',           '美妆',   459.00,  1, 2, 'alipay',   '深圳', '2026-10-27 13:41:58'),
('NO20261030024', '孔明',   '13600136024', '羽绒服',           '服饰',   899.00,  1, 4, 'wechat',   '北京', '2026-10-30 17:05:26'),
('NO20261102025', '杜鹃',   '13500135025', '电饭煲',           '家电',   599.00,  1, 4, 'alipay',   '杭州', '2026-11-02 10:38:14'),
('NO20261105026', '汪洋',   '13400134026', '巧克力礼盒',       '食品',   228.00,  2, 1, 'wechat',   '广州', '2026-11-05 19:22:47'),
('NO20261108027', '姚远',   '13300133027', '降噪耳机',         '数码',   1599.00, 1, 4, 'alipay',   '上海', '2026-11-08 09:49:03'),
('NO20261110028', '谭晶',   '13200134028', '针织围巾',         '服饰',   139.00,  2, 4, 'wechat',   '成都', '2026-11-10 14:16:35'),
('NO20261112029', '廖凯',   '13100131029', '除螨仪',           '家电',   499.00,  1, 5, 'unionpay', '武汉', '2026-11-12 20:54:21'),
('NO20261115030', '邹雨',   '13000130030', '香水',             '美妆',   689.00,  1, 4, 'alipay',   '深圳', '2026-11-15 11:31:58');

-- Text2SQL readonly account: SELECT only, for AI-generated queries (see application.yml spring.datasource.readonly)
CREATE USER IF NOT EXISTS 'lion_query_ro'@'%' IDENTIFIED BY 'Lion_ro_2026';
GRANT SELECT ON lion_agent_4j.* TO 'lion_query_ro'@'%';

-- ====================================================================
-- 模型管理(t_model_config): 页面化维护 LLM 接入配置(站点/密钥/模型名/参数)
-- 一期仅接入 chat 用途; api_key 以 AES-256-CBC 加密落库(密钥: MODEL_KEY_SECRET)
-- ====================================================================
CREATE TABLE IF NOT EXISTS t_model_config (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name           VARCHAR(64)  NOT NULL COMMENT '展示名(唯一), 如: 千问-plus-生产',
  provider       VARCHAR(32)  NOT NULL DEFAULT 'openai-compatible' COMMENT '协议族',
  base_url       VARCHAR(255) NOT NULL COMMENT '站点地址(OpenAI 兼容入口)',
  api_key_cipher VARCHAR(512) NOT NULL COMMENT 'API Key(AES 加密密文, 明文永不落库)',
  model_name     VARCHAR(64)  NOT NULL COMMENT '模型名, 如 qwen-plus / deepseek-v3',
  purpose        VARCHAR(16)  NOT NULL DEFAULT 'chat' COMMENT '用途: chat/embedding/rerank/image',
  temperature    DECIMAL(3,2) NULL COMMENT '温度(可空=模型默认)',
  timeout_ms     INT          NULL COMMENT '请求超时(ms)',
  enabled        TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  is_default     TINYINT      NOT NULL DEFAULT 0 COMMENT '同用途默认模型(至多一条)',
  status         VARCHAR(16)  NOT NULL DEFAULT 'untested' COMMENT '最近连通测试结果: untested/ok/fail',
  remark         VARCHAR(255) NULL COMMENT '备注',
  create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time    DATETIME     NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模型接入配置(页面化管理, 运行时动态生效)';

-- ====================================================================
-- MCP 服务注册(t_mcp_service): 页面化维护任意外部 MCP, 运行时动态生效
-- - headers_cipher: 自定义请求头 JSON 经 AES 加密后落库(密钥同 MODEL_KEY_SECRET), 明文永不落库
-- - 传输: http(Streamable HTTP, 兼容 SSE 通道) / stdio / websocket
-- - enabled=1 的服务由 DynamicMcpToolProvider 在每次对话时聚合进工具集, 启停无需重启
-- ====================================================================
CREATE TABLE IF NOT EXISTS t_mcp_service (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name             VARCHAR(64)  NOT NULL COMMENT '展示名(唯一)',
  code             VARCHAR(32)  NOT NULL COMMENT '服务编码(唯一, 同时作 MCP 客户端 key 消歧工具名)',
  category         VARCHAR(32)  NOT NULL DEFAULT '其他' COMMENT '分类(信息检索/内容生成/开发工具/...)',
  provider         VARCHAR(64)  NULL COMMENT '服务提供方',
  description      VARCHAR(500) NULL COMMENT '简介',
  icon             VARCHAR(255) NULL COMMENT '图标(emoji 或图片 URL)',
  icon_color       VARCHAR(16)  NULL COMMENT '图标底色',
  transport        VARCHAR(16)  NOT NULL DEFAULT 'http' COMMENT '传输: http/stdio/websocket',
  url              VARCHAR(255) NULL COMMENT 'http/websocket 服务地址',
  command          TEXT         NULL COMMENT 'stdio 启动命令(JSON 数组)',
  headers_cipher   VARCHAR(1024) NULL COMMENT '自定义请求头(AES 加密的 JSON, 明文不落库)',
  env_json         TEXT         NULL COMMENT 'stdio 环境变量(JSON 对象)',
  protocol_version VARCHAR(32)  NULL COMMENT 'MCP 协议版本(空=客户端默认)',
  timeout_seconds  INT          NOT NULL DEFAULT 60 COMMENT '连接/调用超时(秒)',
  enabled          TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  status           VARCHAR(16)  NOT NULL DEFAULT 'untested' COMMENT '连通状态: untested/ok/fail(手动测试)/down(巡检失败)/persistent-down(连续失败≥阈值)',
  last_error       VARCHAR(500) NULL COMMENT '最近失败原因',
  tool_count       INT          NOT NULL DEFAULT 0 COMMENT '最近发现的工具数',
  last_test_time   DATETIME     NULL COMMENT '最近测试时间(手动)',
  patrol_enabled   TINYINT      NOT NULL DEFAULT 1 COMMENT '健康巡检开关: 1 开 / 0 关',
  consecutive_failures INT      NOT NULL DEFAULT 0 COMMENT '巡检连续失败次数',
  last_patrol_time DATETIME     NULL COMMENT '最近巡检时间(系统定时)',
  remark           VARCHAR(255) NULL COMMENT '备注',
  create_by        BIGINT       NULL COMMENT '创建人',
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time      DATETIME     NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_mcp_name (name),
  UNIQUE KEY uk_mcp_code (code),
  KEY idx_mcp_category (category),
  KEY idx_mcp_enabled (enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MCP 服务注册(页面化维护, 运行时动态生效)';

-- 存量库升级(若此前已建库, 手工执行本段):
-- ALTER TABLE t_mcp_service ADD COLUMN protocol_version VARCHAR(32) NULL COMMENT 'MCP 协议版本';
-- ALTER TABLE t_mcp_service
--   ADD COLUMN patrol_enabled TINYINT NOT NULL DEFAULT 1 COMMENT '健康巡检开关: 1 开 / 0 关',
--   ADD COLUMN consecutive_failures INT NOT NULL DEFAULT 0 COMMENT '巡检连续失败次数',
--   ADD COLUMN last_patrol_time DATETIME NULL COMMENT '最近巡检时间(系统定时)';

-- ============================================================
-- 智能填表: 表单模板 + 抽取任务
-- 通用引擎只认「字段定义」, 不认识任何业务实体; 新增表单 = 插一条模板。
-- fields_json 结构: [{key,label,type,format,required,hint,options,rules}]
-- type(基础类型): string / text / number / decimal / date / boolean / enum
-- format(格式约束, 仅文本类可用): phone / email / url / idcard / creditcode
-- rules(约束数组, 可叠加): {kind:pattern|length|range|cross, ...}
--   例: 手机号 = "type":"string" + "format":"phone", 不再作为独立类型
-- ============================================================

CREATE TABLE IF NOT EXISTS t_form_template (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code             VARCHAR(64)  NOT NULL COMMENT '模板编码(唯一, 调用方据此选择表单)',
  name             VARCHAR(64)  NOT NULL COMMENT '模板名称',
  description      VARCHAR(500) NULL COMMENT '用途说明',
  category         VARCHAR(32)  NOT NULL DEFAULT '通用' COMMENT '分类(售后/财务/人事/通用)',
  fields_json      LONGTEXT     NOT NULL COMMENT '字段定义 JSON 数组',
  enabled          TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  create_by        BIGINT       NULL COMMENT '创建人(预置数据为空, 不影响权限)',
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time      DATETIME     NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_form_tpl_code (code),
  KEY idx_form_tpl_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能填表-表单模板';

CREATE TABLE IF NOT EXISTS t_form_fill_task (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  user_id          BIGINT       NOT NULL COMMENT '归属用户',
  template_id      BIGINT       NULL COMMENT '模板 id(内联字段定义时为空)',
  template_code    VARCHAR(64)  NULL COMMENT '模板编码快照',
  template_name    VARCHAR(64)  NULL COMMENT '模板名称快照',
  input_type       VARCHAR(16)  NOT NULL DEFAULT 'TEXT' COMMENT '素材类型: TEXT / IMAGE',
  input_text       LONGTEXT     NULL COMMENT '送入模型的文本(图片为 VL 识别结果)',
  status           VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'EXTRACTED / CONFIRMED / CANCELLED / FAILED',
  field_json       LONGTEXT     NULL COMMENT '字段明细(值/置信度/来源/状态)',
  result_json      LONGTEXT     NULL COMMENT '用户确认后的最终值',
  strategy         VARCHAR(32)  NULL COMMENT '实际生效的结构化输出策略',
  cost_ms          INT          NOT NULL DEFAULT 0 COMMENT '抽取耗时(毫秒)',
  token_used       INT          NOT NULL DEFAULT 0 COMMENT 'Token 消耗(估算, 来自 llm_call_log 同源监听器为空时记 0)',
  error_msg        VARCHAR(500) NULL COMMENT '失败原因',
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time      DATETIME     NULL,
  PRIMARY KEY (id),
  KEY idx_form_task_user (user_id),
  KEY idx_form_task_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能填表-抽取任务';

-- 预置示例模板(开箱可用; 与页面新建的模板无差别, 可随意编辑/删除)
INSERT INTO t_form_template (code, name, description, category, fields_json) VALUES
('after_sale_ticket', '售后工单', '从客户聊天记录或截图中提取工单要素', '售后', '[
  {"key":"customer_name","label":"客户姓名","type":"string","required":true,"hint":"客户或联系人姓名"},
  {"key":"phone","label":"手机号","type":"string","format":"phone","required":true},
  {"key":"order_no","label":"订单号","type":"string","required":true},
  {"key":"product","label":"商品","type":"string"},
  {"key":"issue_type","label":"问题类型","type":"enum","options":["物流问题","质量问题","客服态度","价格问题","其他"]},
  {"key":"urgency","label":"紧急度","type":"enum","options":["高","中","低"]},
  {"key":"demand","label":"客户诉求","type":"text"}
]')
ON DUPLICATE KEY UPDATE code = code;  -- 已存在则原样保留, 不覆盖页面上改过的内容

INSERT INTO t_form_template (code, name, description, category, fields_json) VALUES
('invoice_claim', '发票报销', '从发票照片或票面文字中提取报销要素', '财务', '[
  {"key":"invoice_no","label":"发票号码","type":"string","required":true},
  {"key":"invoice_date","label":"开票日期","type":"date","required":true},
  {"key":"amount","label":"价税合计","type":"decimal","required":true},
  {"key":"tax_amount","label":"税额","type":"decimal"},
  {"key":"seller","label":"销售方","type":"string"},
  {"key":"tax_no","label":"纳税人识别号","type":"string"}
]')
ON DUPLICATE KEY UPDATE code = code;  -- 已存在则原样保留, 不覆盖页面上改过的内容

INSERT INTO t_form_template (code, name, description, category, fields_json) VALUES
('customer_profile', '客户资料登记', '从名片或资质文件中提取客户主数据', '人事', '[
  {"key":"company","label":"公司名称","type":"string","required":true},
  {"key":"contact","label":"联系人","type":"string","required":true},
  {"key":"title","label":"职位","type":"string"},
  {"key":"phone","label":"电话","type":"string","format":"phone"},
  {"key":"email","label":"邮箱","type":"string","format":"email"},
  {"key":"credit_code","label":"统一信用代码","type":"string","format":"creditcode"}
]')
ON DUPLICATE KEY UPDATE code = code;  -- 已存在则原样保留, 不覆盖页面上改过的内容

-- 约束能力演示模板: 一份模板覆盖全部规则类型
--   格式  : phone / email / url / idcard / creditcode
--   长度  : min+max、仅 min、仅 max
--   区间  : 数值区间、日期区间、仅下界
--   正则  : pattern + 自定义提示语
--   跨字段: lt / lte / gt / gte / eq / ne 六种比较符, 且构成无环依赖图
-- 转义说明: 正则里的 \d 在本文件中写作 4 个反斜杠 —— MySQL 字符串吞掉一层、
--           JSON 解析再吞掉一层, 最终 Java 拿到的是 \d; 手工复制到别处时勿删减。
INSERT INTO t_form_template (code, name, description, category, fields_json) VALUES
('purchase_contract', '采购合同要素登记', '约束能力演示模板: 覆盖手机号/邮箱/网址/身份证/信用代码五种格式、长度、数值与日期区间、正则、跨字段六种比较符', '财务', '[
  {"key":"contract_no","label":"合同编号","type":"string","required":true,
   "hint":"取合同首页右上角编号，形如 HT-2026-0001",
   "rules":[
     {"kind":"pattern","pattern":"^HT-\\\\d{4}-\\\\d{4}$","message":"合同编号应为 HT-年份-四位序号"},
     {"kind":"length","minLength":12,"maxLength":12}
   ]},
  {"key":"original_no","label":"原合同编号","type":"string",
   "hint":"续签或变更时填原合同编号，首次签订留空",
   "rules":[{"kind":"cross","field":"contract_no","op":"ne","message":"原合同编号不能与本合同编号相同"}]},
  {"key":"contract_name","label":"合同名称","type":"string","required":true,
   "hint":"取合同标题全文，不要取正文里的简称",
   "rules":[{"kind":"length","minLength":4,"maxLength":60}]},
  {"key":"contract_type","label":"合同类型","type":"enum","required":true,
   "hint":"按合同性质归类，判断不了选「框架协议」",
   "options":["采购合同","服务合同","租赁合同","框架协议"]},
  {"key":"owner_dept","label":"归口部门","type":"string","required":true,
   "hint":"我方承办部门名称",
   "rules":[{"kind":"length","maxLength":20,"message":"部门名称不超过 20 字"}]},
  {"key":"supplier_name","label":"供应商名称","type":"string","required":true,
   "hint":"取乙方全称，与营业执照一致",
   "rules":[{"kind":"length","minLength":2,"maxLength":50}]},
  {"key":"supplier_phone","label":"供应商电话","type":"string","format":"phone","required":true,
   "hint":"取合同落款处的联系电话，座机请带区号"},
  {"key":"supplier_email","label":"供应商邮箱","type":"string","format":"email",
   "hint":"取通知条款中约定的邮箱"},
  {"key":"supplier_site","label":"供应商官网","type":"string","format":"url",
   "hint":"合同附件或名片中的网址，没有就留空"},
  {"key":"credit_code","label":"统一社会信用代码","type":"string","format":"creditcode","required":true,
   "hint":"18 位，取营业执照或合同抬头下方"},
  {"key":"legal_idcard","label":"法人身份证号","type":"string","format":"idcard",
   "hint":"仅在授权文件中有则填，否则留空"},
  {"key":"contact_name","label":"联系人","type":"string","required":true,
   "hint":"乙方项目对接人姓名",
   "rules":[{"kind":"length","minLength":2}]},
  {"key":"contact_phone","label":"联系人手机","type":"string","format":"phone",
   "hint":"11 位手机号，优先取签字页手写号码"},
  {"key":"sign_date","label":"签订日期","type":"date","required":true,
   "hint":"双方最后签字盖章的日期，格式 YYYY-MM-DD",
   "rules":[{"kind":"range","min":"2024-01-01","max":"2030-12-31"}]},
  {"key":"start_date","label":"生效日期","type":"date","required":true,
   "hint":"合同约定的生效日；未约定则等于签订日期",
   "rules":[{"kind":"cross","field":"end_date","op":"lte","message":"生效日期不能晚于到期日期"}]},
  {"key":"end_date","label":"到期日期","type":"date","required":true,
   "hint":"合同终止日；长期合同留空"},
  {"key":"delivery_date","label":"交货日期","type":"date",
   "hint":"约定的交付完成日",
   "rules":[
     {"kind":"cross","field":"start_date","op":"gte","message":"交货日期不能早于生效日期"},
     {"kind":"cross","field":"arrival_date","op":"eq","message":"交货日期应与到货日期为同一天"}
   ]},
  {"key":"arrival_date","label":"到货日期","type":"date",
   "hint":"实际签收日，取签收单日期"},
  {"key":"accept_date","label":"验收日期","type":"date",
   "hint":"验收单签署日",
   "rules":[{"kind":"cross","field":"delivery_date","op":"gte","message":"验收日期不能早于交货日期"}]},
  {"key":"warranty_end","label":"质保到期","type":"date",
   "hint":"质保期截止日；无质保条款留空",
   "rules":[
     {"kind":"cross","field":"accept_date","op":"gt","message":"质保到期应晚于验收日期"},
     {"kind":"range","min":"2024-01-01","message":"质保到期不早于 2024-01-01"}
   ]},
  {"key":"amount","label":"合同金额(元)","type":"decimal","required":true,
   "hint":"不含税金额，去掉千分位与货币符号",
   "rules":[{"kind":"range","min":"0.01","max":"100000000","message":"合同金额应在 0.01 ~ 1 亿元之间"}]},
  {"key":"tax_rate","label":"税率(%)","type":"number",
   "hint":"如 13 表示 13%，不要带百分号",
   "rules":[{"kind":"range","min":"0","max":"13"}]},
  {"key":"tax_amount","label":"税额(元)","type":"decimal",
   "hint":"增值税额，通常等于金额×税率",
   "rules":[
     {"kind":"range","min":"0.01"},
     {"kind":"cross","field":"amount","op":"lt","message":"税额应小于合同金额"}
   ]},
  {"key":"total_amount","label":"价税合计(元)","type":"decimal",
   "hint":"含税总价，取大写金额对应的小写",
   "rules":[{"kind":"cross","field":"amount","op":"gte","message":"价税合计不应小于合同金额"}]},
  {"key":"payment_days","label":"付款账期(天)","type":"number",
   "hint":"验收合格后多少天内付款",
   "rules":[{"kind":"range","min":"1","max":"180"}]},
  {"key":"is_framework","label":"是否框架合同","type":"boolean",
   "hint":"只约定合作框架、不约定具体数量的填「是」"},
  {"key":"invoice_type","label":"发票类型","type":"enum",
   "hint":"按付款条款约定填写",
   "options":["增值税专用发票","增值税普通发票","电子发票","无需发票"]},
  {"key":"remark","label":"备注","type":"text",
   "hint":"特殊条款摘要，如违约金比例、争议解决方式",
   "rules":[{"kind":"length","maxLength":500}]}
]')
ON DUPLICATE KEY UPDATE code = code;  -- 已存在则原样保留, 不覆盖页面上改过的内容