-- =====================================================================
-- 车间程序调试与维修报工系统 · 后端表结构
-- 目标库：MySQL 8.x（现有 workshop 库）
-- 首次安装完成基础表及 RBAC 后，再执行 upgrade-repair-workflow.sql 安装排班与维修协作。
-- 再执行 upgrade-workflow-management.sql 安装车间流程规则与领导管理权限。
-- 执行 upgrade-reports.sql 为管理员、车间主任与维修主管配置统计和导出权限。
-- 约定：
--   1. 业务过程数据 append-only：只新增记录，不提供 UPDATE 历史/DELETE 入口；
--      主单当前状态字段允许随新事件演进，历史过程在子表与 biz_event 中保留。
--   2. 所有业务表保留 created_by / created_time / updated_by / updated_time 审计字段。
--   3. 时间统一使用 Asia/Hong_Kong 业务口径，存储为 DATETIME。
--   4. 单号规则：工单 WO-yyyyMMdd-NNN（调试与维修共用日序列）、
--      采购 PR-yyyyMMdd-NNN + 组号 PG-NNNNNN + 版本 V{n}、操作流水 OP-NNNNNN。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 一、组织与基础资料（Web 超管维护，App 只读候选）
-- 现有 user/role/permission 表无法承载工厂-车间-产线-机台层级与产品工序关联，
-- 故新增下列基础资料表。
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `factory` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `code`         VARCHAR(32)  NOT NULL COMMENT '工厂编号',
    `name`         VARCHAR(100) NOT NULL COMMENT '工厂名称',
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED/DISABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_factory_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '工厂';

CREATE TABLE IF NOT EXISTS `workshop` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `factory_id`   BIGINT       NOT NULL,
    `code`         VARCHAR(32)  NOT NULL COMMENT '车间编号',
    `name`         VARCHAR(100) NOT NULL COMMENT '车间名称',
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_workshop_code` (`factory_id`, `code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '车间（不得将产线等同车间）';

CREATE TABLE IF NOT EXISTS `production_line` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `factory_id`   BIGINT       NOT NULL,
    `workshop_id`  BIGINT       NOT NULL,
    `code`         VARCHAR(32)  NOT NULL,
    `name`         VARCHAR(100) NOT NULL,
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_line_code` (`workshop_id`, `code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '产线';

CREATE TABLE IF NOT EXISTS `machine` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `factory_id`   BIGINT       NOT NULL,
    `workshop_id`  BIGINT       NOT NULL,
    `line_id`      BIGINT       NULL COMMENT '所属产线，可空；非空时必须与机台同车间',
    `code`         VARCHAR(32)  NOT NULL COMMENT '机台号，照片水印使用',
    `name`         VARCHAR(100) NULL,
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_machine_code` (`workshop_id`, `code`),
    KEY `idx_machine_workshop` (`workshop_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '机台台账';

CREATE TABLE IF NOT EXISTS `fixture_asset` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `factory_id`   BIGINT       NOT NULL,
    `workshop_id`  BIGINT       NOT NULL,
    `code`         VARCHAR(32)  NOT NULL COMMENT '检具编号',
    `name`         VARCHAR(100) NOT NULL,
    `station`      VARCHAR(100) NULL COMMENT '所在工位',
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_fixture_code` (`workshop_id`, `code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '检具台账';

CREATE TABLE IF NOT EXISTS `product` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `code`         VARCHAR(32)  NOT NULL,
    `model`        VARCHAR(100) NOT NULL COMMENT '产品型号',
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_product_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '调试产品';

CREATE TABLE IF NOT EXISTS `process_info` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `code`         VARCHAR(32)  NOT NULL,
    `name`         VARCHAR(100) NOT NULL,
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_process_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '工序（process 为 MySQL 保留字，故表名 process_info）';

CREATE TABLE IF NOT EXISTS `product_process` (
    `id`           BIGINT   NOT NULL AUTO_INCREMENT,
    `product_id`   BIGINT   NOT NULL,
    `process_id`   BIGINT   NOT NULL,
    `created_by`   BIGINT   NULL,
    `created_time` DATETIME NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_product_process` (`product_id`, `process_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '产品可用工序关联';

CREATE TABLE IF NOT EXISTS `fault_type` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT,
    `code`         VARCHAR(32)  NOT NULL,
    `name`         VARCHAR(100) NOT NULL,
    `status`       VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
    `created_by`   BIGINT       NULL,
    `created_time` DATETIME     NULL,
    `updated_by`   BIGINT       NULL,
    `updated_time` DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_fault_type_code` (`code`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '故障分类字典';

-- ---------------------------------------------------------------------
-- 二、账号扩展：现有 user 表缺少工号、展示称呼、工厂/车间归属与可用端，
-- 无法做派工候选与车间数据隔离，故新增字段（不重建表、不删除历史）。
-- ---------------------------------------------------------------------
ALTER TABLE `user`
    ADD COLUMN `employee_no`  VARCHAR(32)  NULL COMMENT '工号，工厂内唯一',
    ADD COLUMN `display_name` VARCHAR(64)  NULL COMMENT '展示称呼（职务编号或姓名）',
    ADD COLUMN `factory_id`   BIGINT       NULL COMMENT '所属工厂',
    ADD COLUMN `workshop_id`  BIGINT       NULL COMMENT '所属车间，业务岗位必填',
    ADD COLUMN `client_scope` VARCHAR(16)  NOT NULL DEFAULT 'BOTH' COMMENT 'APP/WEB/BOTH 可用端';
ALTER TABLE `user` ADD UNIQUE KEY `uk_user_employee_no` (`employee_no`);

-- ---------------------------------------------------------------------
-- 三、调试线
-- 调试主单 + 准备确认 + 派发批次 + 现场反馈 + 调试轮次（含检验结论）+ 不合格尺寸
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `debug_order` (
    `id`                   BIGINT        NOT NULL AUTO_INCREMENT,
    `order_no`             VARCHAR(32)   NOT NULL COMMENT '调试单号 WO-yyyyMMdd-NNN，原单重派与返工均沿用',
    `factory_id`           BIGINT        NOT NULL,
    `workshop_id`          BIGINT        NOT NULL,
    `line_id`              BIGINT        NULL,
    `machine_id`           BIGINT        NOT NULL,
    `machine_code`         VARCHAR(32)   NOT NULL COMMENT '机台快照，用于水印与历史展示',
    `machine_name`         VARCHAR(100)  NULL,
    `product_id`           BIGINT        NOT NULL,
    `product_model`        VARCHAR(100)  NOT NULL,
    `process_id`           BIGINT        NOT NULL,
    `process_name`         VARCHAR(100)  NOT NULL,
    `program_description`  VARCHAR(1000) NULL COMMENT '程序调试说明',
    `preparation_status`   VARCHAR(16)   NOT NULL COMMENT 'UNFINISHED/COMPLETED',
    `status`               VARCHAR(20)   NOT NULL COMMENT 'PENDING_PREP/WAIT_ACCEPT/DEBUGGING/WAIT_INSPECT/REWORKING/QUALIFIED/VOIDED',
    `current_assignee_id`  BIGINT        NULL,
    `assignee_snapshot`    VARCHAR(200)  NULL COMMENT '当前调试员身份快照',
    `first_dispatched_at`  DATETIME      NULL COMMENT '首次派单时间，统计归属，重派不覆盖',
    `latest_dispatched_at` DATETIME      NULL,
    `current_dispatch_no`  INT           NOT NULL DEFAULT 0,
    `current_round_no`     INT           NOT NULL DEFAULT 1,
    `rework_count`         INT           NOT NULL DEFAULT 0 COMMENT '有效不合格导致的返工次数',
    `correction_count`     INT           NOT NULL DEFAULT 0 COMMENT '误判纠错次数，另记',
    `expected_at`          DATETIME      NULL,
    `remark`               VARCHAR(1000) NULL,
    `completed_at`         DATETIME      NULL,
    `void_reason`          VARCHAR(1000) NULL,
    `void_by`              BIGINT        NULL,
    `void_at`              DATETIME      NULL,
    `business_version`     INT           NOT NULL DEFAULT 0 COMMENT '乐观锁版本，每次状态动作递增',
    `created_by`           BIGINT        NULL,
    `created_time`         DATETIME      NULL,
    `updated_by`           BIGINT        NULL,
    `updated_time`         DATETIME      NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_debug_order_no` (`order_no`),
    KEY `idx_debug_order_scope` (`workshop_id`, `status`),
    KEY `idx_debug_order_dispatch` (`workshop_id`, `first_dispatched_at`),
    KEY `idx_debug_order_assignee` (`current_assignee_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '程序调试单主表（只计单数，无产品件数字段）';

CREATE TABLE IF NOT EXISTS `debug_prep_record` (
    `id`                   BIGINT        NOT NULL AUTO_INCREMENT,
    `order_no`             VARCHAR(32)   NOT NULL,
    `result`               VARCHAR(16)   NOT NULL COMMENT 'UNFINISHED/COMPLETED',
    `items`                VARCHAR(500)  NULL COMMENT '准备项目，多选逗号分隔',
    `description`          VARCHAR(1000) NULL,
    `related_feedback_no`  VARCHAR(32)   NULL COMMENT '处理现场反馈时关联原反馈',
    `confirmed_by`         BIGINT        NOT NULL,
    `confirmed_snapshot`   VARCHAR(200)  NULL,
    `confirmed_at`         DATETIME      NOT NULL,
    `operation_no`         VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    KEY `idx_prep_order` (`order_no`, `confirmed_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '准备确认记录（append-only，历史确认保留）';

CREATE TABLE IF NOT EXISTS `debug_dispatch` (
    `id`                     BIGINT        NOT NULL AUTO_INCREMENT,
    `order_no`               VARCHAR(32)   NOT NULL,
    `dispatch_no`            INT           NOT NULL COMMENT '派发批次，首次为 1，重派递增',
    `assign_type`            VARCHAR(16)   NOT NULL COMMENT 'DESIGNATED/RANDOM',
    `assignee_id`            BIGINT        NOT NULL,
    `assignee_snapshot`      VARCHAR(200)  NULL,
    `candidate_snapshot`     VARCHAR(2000) NULL COMMENT '候选范围依据',
    `dispatched_by`          BIGINT        NOT NULL,
    `dispatched_snapshot`    VARCHAR(200)  NULL,
    `dispatched_at`          DATETIME      NOT NULL,
    `accepted_by`            BIGINT        NULL,
    `accepted_at`            DATETIME      NULL,
    `operation_no`           VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dispatch` (`order_no`, `dispatch_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '派发批次（不可变，旧批次保留）';

CREATE TABLE IF NOT EXISTS `debug_feedback` (
    `id`                       BIGINT        NOT NULL AUTO_INCREMENT,
    `feedback_no`              VARCHAR(32)   NOT NULL,
    `order_no`                 VARCHAR(32)   NOT NULL,
    `dispatch_no`              INT           NOT NULL,
    `round_no`                 INT           NOT NULL,
    `items`                    VARCHAR(500)  NOT NULL COMMENT '条件不足项，多选',
    `description`              VARCHAR(1000) NOT NULL,
    `feedback_by`              BIGINT        NOT NULL,
    `feedback_snapshot`        VARCHAR(200)  NULL,
    `feedback_at`              DATETIME      NOT NULL,
    `handled`                  TINYINT(1)    NOT NULL DEFAULT 0,
    `handled_by`               BIGINT        NULL,
    `handled_at`               DATETIME      NULL,
    `resolution_description`   VARCHAR(1000) NULL,
    `reissued_dispatch_no`     INT           NULL,
    `operation_no`             VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_feedback_no` (`feedback_no`),
    KEY `idx_feedback_order` (`order_no`, `handled`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '调试员现场准备不足反馈';

CREATE TABLE IF NOT EXISTS `debug_round` (
    `id`                 BIGINT        NOT NULL AUTO_INCREMENT,
    `order_no`           VARCHAR(32)   NOT NULL,
    `round_no`           INT           NOT NULL COMMENT '调试轮次，首轮 1',
    `dispatch_no`        INT           NOT NULL,
    `reason_type`        VARCHAR(20)   NOT NULL COMMENT 'FIRST/REWORK/CORRECTION',
    `description`        VARCHAR(1000) NULL COMMENT '调试或返工说明',
    `submitted_by`       BIGINT        NULL,
    `submitted_snapshot` VARCHAR(200)  NULL,
    `submitted_at`       DATETIME      NULL COMMENT '送检时间',
    `claimed_by`         BIGINT        NULL COMMENT '当前轮领取检验员',
    `claimed_snapshot`   VARCHAR(200)  NULL,
    `claimed_at`         DATETIME      NULL,
    `inspection_result`  VARCHAR(16)   NULL COMMENT 'QUALIFIED/UNQUALIFIED，提交后固化',
    `inspected_by`       BIGINT        NULL,
    `inspected_snapshot` VARCHAR(200)  NULL,
    `inspected_at`       DATETIME      NULL,
    `inspection_remark`  VARCHAR(1000) NULL,
    `correction_reason`  VARCHAR(1000) NULL COMMENT '误判纠错原因',
    `related_round_no`   INT           NULL COMMENT '纠错关联原轮',
    `operation_no`       VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_debug_round` (`order_no`, `round_no`),
    KEY `idx_round_pool` (`order_no`, `inspection_result`, `claimed_by`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '调试轮次与检验结论（同轮仅一条有效结论）';

CREATE TABLE IF NOT EXISTS `debug_defect` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT,
    `order_no`        VARCHAR(32)  NOT NULL,
    `round_no`        INT          NOT NULL,
    `seq`             INT          NOT NULL COMMENT '行序保留',
    `dimension_name`  VARCHAR(100) NOT NULL COMMENT '尺寸名称',
    `standard`        VARCHAR(200) NOT NULL COMMENT '标准要求',
    `measured`        VARCHAR(200) NOT NULL COMMENT '实测值',
    PRIMARY KEY (`id`),
    KEY `idx_defect_round` (`order_no`, `round_no`, `seq`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '不合格尺寸明细（每行三字段完整）';

-- ---------------------------------------------------------------------
-- 四、维修线
-- 维修主单 + 维修轮次（到岗/完工/请求确认/主任结论）+ 待料区间
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `repair_order` (
    `id`                   BIGINT        NOT NULL AUTO_INCREMENT,
    `repair_no`            VARCHAR(32)   NOT NULL COMMENT '维修单号 WO-yyyyMMdd-NNN',
    `factory_id`           BIGINT        NOT NULL,
    `workshop_id`          BIGINT        NOT NULL,
    `object_type`          VARCHAR(16)   NOT NULL COMMENT 'EQUIPMENT/FIXTURE',
    `machine_id`           BIGINT        NULL,
    `machine_code`         VARCHAR(32)   NULL COMMENT '机台或工位水印内容',
    `machine_name`         VARCHAR(100)  NULL,
    `fixture_asset_id`     BIGINT        NULL,
    `object_name`          VARCHAR(100)  NOT NULL,
    `object_code`          VARCHAR(100)  NULL,
    `station`              VARCHAR(100)  NULL COMMENT '检具所在工位',
    `fault_description`    VARCHAR(1000) NOT NULL,
    `fault_type`           VARCHAR(32)   NULL,
    `urgency`              VARCHAR(16)   NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/URGENT',
    `expected_at`          DATETIME      NULL,
    `remark`               VARCHAR(1000) NULL,
    `assign_type`          VARCHAR(16)   NOT NULL COMMENT 'DESIGNATED/RANDOM',
    `assignee_id`          BIGINT        NOT NULL,
    `assignee_snapshot`    VARCHAR(200)  NULL,
    `dispatched_at`        DATETIME      NOT NULL COMMENT '报修派工时间，统计归属',
    `dispatched_by`        BIGINT        NOT NULL,
    `dispatched_snapshot`  VARCHAR(200)  NULL,
    `status`               VARCHAR(20)   NOT NULL COMMENT 'WAIT_ACCEPT/REPAIRING/PURCHASING/WAIT_CONFIRM/REWORKING/SUCCESS/VOIDED',
    `current_round_no`     INT           NOT NULL DEFAULT 1,
    `rework_count`         INT           NOT NULL DEFAULT 0,
    `correction_count`     INT           NOT NULL DEFAULT 0,
    `accepted_at`          DATETIME      NULL COMMENT '首轮接单时间，响应时长起点',
    `done_at`              DATETIME      NULL COMMENT '主任确认成功时间',
    `downtime_start`       DATETIME      NULL COMMENT '独立停机起，不得用维修工时替代',
    `downtime_end`         DATETIME      NULL,
    `void_reason`          VARCHAR(1000) NULL,
    `void_by`              BIGINT        NULL,
    `void_at`              DATETIME      NULL,
    `business_version`     INT           NOT NULL DEFAULT 0,
    `created_by`           BIGINT        NULL,
    `created_time`         DATETIME      NULL,
    `updated_by`           BIGINT        NULL,
    `updated_time`         DATETIME      NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_repair_no` (`repair_no`),
    KEY `idx_repair_scope` (`workshop_id`, `status`),
    KEY `idx_repair_dispatch` (`workshop_id`, `dispatched_at`),
    KEY `idx_repair_assignee` (`assignee_id`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '维修单主表（设备与检具复用同一状态机）';

CREATE TABLE IF NOT EXISTS `repair_round` (
    `id`                    BIGINT        NOT NULL AUTO_INCREMENT,
    `repair_no`             VARCHAR(32)   NOT NULL,
    `round_no`              INT           NOT NULL,
    `reason_type`           VARCHAR(20)   NOT NULL COMMENT 'FIRST/REWORK/CORRECTION',
    `started_at`            DATETIME      NULL COMMENT '本轮首次有效到岗照时间',
    `finished_at`           DATETIME      NULL COMMENT '本轮首次有效完工照时间',
    `confirm_requested_at`  DATETIME      NULL COMMENT '维修员请求主任到场时间，不等于完工时间',
    `confirm_result`        VARCHAR(16)   NULL COMMENT 'SUCCESS/REWORK，提交后固化',
    `confirm_reason`        VARCHAR(1000) NULL,
    `confirm_by`            BIGINT        NULL,
    `confirm_snapshot`      VARCHAR(200)  NULL,
    `confirm_at`            DATETIME      NULL,
    `correction_reason`     VARCHAR(1000) NULL,
    `related_round_no`      INT           NULL,
    `operation_no`          VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_repair_round` (`repair_no`, `round_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '维修轮次与主任确认结论';

CREATE TABLE IF NOT EXISTS `repair_wait_record` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT,
    `repair_no`     VARCHAR(32)   NOT NULL,
    `round_no`      INT           NOT NULL,
    `purchase_no`   VARCHAR(32)   NULL COMMENT '关联采购版本单号',
    `started_at`    DATETIME      NOT NULL COMMENT '待料开始',
    `ended_at`      DATETIME      NULL COMMENT '待料结束，结束不得早于开始',
    `resume_reason` VARCHAR(1000) NULL COMMENT '例外恢复原因',
    `started_by`    BIGINT        NULL,
    `ended_by`      BIGINT        NULL,
    `operation_no`  VARCHAR(32)   NULL,
    PRIMARY KEY (`id`),
    KEY `idx_wait_repair` (`repair_no`, `round_no`, `started_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '待料区间（多段取并集计入待料时长，维修工时不扣减）';

-- ---------------------------------------------------------------------
-- 五、维修物品采购
-- 采购版本单（每版本一行，驳回后重提递增版本）+ 物品明细
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `purchase_order` (
    `id`                     BIGINT        NOT NULL AUTO_INCREMENT,
    `purchase_no`            VARCHAR(32)   NOT NULL COMMENT '采购版本单号 PR-yyyyMMdd-NNN',
    `group_no`               VARCHAR(32)   NOT NULL COMMENT '采购组号 PG-NNNNNN，重提沿用',
    `version`                INT           NOT NULL COMMENT '申请版本，首版 1',
    `previous_purchase_no`   VARCHAR(32)   NULL COMMENT '上一已驳回版本',
    `repair_no`              VARCHAR(32)   NOT NULL,
    `factory_id`             BIGINT        NOT NULL,
    `workshop_id`            BIGINT        NOT NULL,
    `status`                 VARCHAR(20)   NOT NULL COMMENT 'PENDING_APPROVAL/APPROVED/REJECTED/PROCURING/ARRIVED/RECEIVED',
    `requester_id`           BIGINT        NOT NULL,
    `requester_snapshot`     VARCHAR(200)  NULL,
    `submitted_at`           DATETIME      NOT NULL,
    `approval_result`        VARCHAR(16)   NULL COMMENT 'APPROVED/REJECTED，同版本仅一条有效决定',
    `approval_reason`        VARCHAR(1000) NULL,
    `approval_by`            BIGINT        NULL,
    `approval_snapshot`      VARCHAR(200)  NULL,
    `approval_at`            DATETIME      NULL,
    `procuring_by`           BIGINT        NULL,
    `procuring_snapshot`     VARCHAR(200)  NULL,
    `procuring_at`           DATETIME      NULL,
    `procuring_description`  VARCHAR(1000) NULL,
    `arrived_by`             BIGINT        NULL,
    `arrived_snapshot`       VARCHAR(200)  NULL,
    `arrived_at`             DATETIME      NULL,
    `received_by`            BIGINT        NULL,
    `received_snapshot`      VARCHAR(200)  NULL,
    `received_at`            DATETIME      NULL,
    `business_version`       INT           NOT NULL DEFAULT 0,
    `created_by`             BIGINT        NULL,
    `created_time`           DATETIME      NULL,
    `updated_by`             BIGINT        NULL,
    `updated_time`           DATETIME      NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_purchase_no` (`purchase_no`),
    UNIQUE KEY `uk_purchase_group_version` (`group_no`, `version`),
    KEY `idx_purchase_repair` (`repair_no`, `status`),
    KEY `idx_purchase_scope` (`workshop_id`, `status`, `submitted_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '采购申请版本单（提交后不可删除，驳回新增版本）';

CREATE TABLE IF NOT EXISTS `purchase_item` (
    `id`            BIGINT         NOT NULL AUTO_INCREMENT,
    `purchase_no`   VARCHAR(32)    NOT NULL,
    `seq`           INT            NOT NULL,
    `name`          VARCHAR(100)   NOT NULL COMMENT '物品名称',
    `specification` VARCHAR(200)   NOT NULL COMMENT '规格型号',
    `quantity`      DECIMAL(12, 3) NOT NULL COMMENT '数量，正数',
    `unit`          VARCHAR(20)    NULL COMMENT '单位',
    `purpose`       VARCHAR(500)   NOT NULL COMMENT '用途',
    PRIMARY KEY (`id`),
    KEY `idx_purchase_item` (`purchase_no`, `seq`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '采购物品明细（行序保留）';

-- ---------------------------------------------------------------------
-- 六、附件与图片（对象存储 MinIO，append-only，补拍只追加）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `attachment` (
    `id`                  BIGINT        NOT NULL AUTO_INCREMENT,
    `attachment_no`       VARCHAR(32)   NOT NULL,
    `biz_type`            VARCHAR(20)   NOT NULL COMMENT 'DEBUG/REPAIR/PURCHASE/FEEDBACK',
    `biz_no`              VARCHAR(32)   NOT NULL,
    `round_no`            INT           NULL,
    `dispatch_no`         INT           NULL,
    `purchase_version`    INT           NULL,
    `stage`               VARCHAR(32)   NOT NULL COMMENT 'STATION/PRODUCT/EVIDENCE/FEEDBACK/FAULT/ARRIVAL/COMPLETION/CONFIRM/PURCHASE_EVIDENCE/ARRIVED/SUPPLEMENT',
    `machine_code`        VARCHAR(64)   NULL COMMENT '水印内容（工位照、到岗照必有）',
    `object_key`          VARCHAR(500)  NOT NULL COMMENT 'MinIO 原图对象键',
    `watermarked_key`     VARCHAR(500)  NULL COMMENT '水印图对象键，暂留空',
    `content_type`        VARCHAR(100)  NULL,
    `file_size`           BIGINT        NULL,
    `shot_at`             DATETIME      NULL COMMENT '拍摄时间（设备时间）',
    `uploaded_at`         DATETIME      NOT NULL COMMENT '服务器确认时间',
    `uploader_id`         BIGINT        NOT NULL,
    `uploader_snapshot`   VARCHAR(200)  NULL,
    `related_original_no` VARCHAR(32)   NULL COMMENT '补拍关联原照',
    `supplement_reason`   VARCHAR(1000) NULL COMMENT '补拍原因',
    `client_record_id`    VARCHAR(64)   NULL COMMENT '弱网本地记录号，重传保持一致',
    `sync_status`         VARCHAR(16)   NOT NULL DEFAULT 'CONFIRMED',
    `operation_no`        VARCHAR(32)   NULL,
    `created_by`          BIGINT        NULL,
    `created_time`        DATETIME      NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_attachment_no` (`attachment_no`),
    UNIQUE KEY `uk_attachment_client` (`biz_type`, `client_record_id`),
    KEY `idx_attachment_biz` (`biz_type`, `biz_no`, `stage`, `round_no`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '照片与其他附件（已提交照片只可追加，不可覆盖或删除）';

-- ---------------------------------------------------------------------
-- 七、审计、幂等、通知待办、序列
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `biz_event` (
    `id`                BIGINT        NOT NULL AUTO_INCREMENT,
    `operation_no`      VARCHAR(32)   NOT NULL COMMENT '操作流水 OP-NNNNNN，固定可追踪',
    `business_type`     VARCHAR(20)   NOT NULL COMMENT 'DEBUG/REPAIR/INSPECTION/PREP/PURCHASE/ATTACHMENT/ACCOUNT',
    `business_no`       VARCHAR(32)   NOT NULL,
    `action`            VARCHAR(40)   NOT NULL,
    `previous_state`    VARCHAR(20)   NULL,
    `next_state`        VARCHAR(20)   NULL,
    `target_record`     VARCHAR(64)   NULL COMMENT '关联原记录',
    `reason`            VARCHAR(1000) NULL,
    `detail`            VARCHAR(2000) NULL,
    `operator_id`       BIGINT        NULL,
    `operator_snapshot` VARCHAR(200)  NULL COMMENT '操作时身份快照，后续改名或换岗不覆盖',
    `occurred_at`       DATETIME      NOT NULL COMMENT '业务生效时间',
    `received_at`       DATETIME      NOT NULL COMMENT '服务器接收时间',
    `request_id`        VARCHAR(64)   NULL,
    `new_biz_no`        VARCHAR(32)   NULL COMMENT '纠错后关联新单或新轮',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_event_operation_no` (`operation_no`),
    KEY `idx_event_business` (`business_no`, `occurred_at`),
    KEY `idx_event_operator` (`operator_id`, `occurred_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '业务事件流水（append-only，任何角色不可删改）';

CREATE TABLE IF NOT EXISTS `biz_request` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT,
    `request_id`    VARCHAR(64)   NOT NULL COMMENT '客户端请求唯一标识',
    `action`        VARCHAR(40)   NOT NULL,
    `business_no`   VARCHAR(32)   NULL,
    `result_json`   VARCHAR(4000) NULL COMMENT '首次成功结果快照，重试返回原结果',
    `operator_id`   BIGINT        NULL,
    `created_time`  DATETIME      NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_request` (`request_id`, `action`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '写动作幂等登记';

CREATE TABLE IF NOT EXISTS `biz_message` (
    `id`            BIGINT        NOT NULL AUTO_INCREMENT,
    `message_no`    VARCHAR(32)   NOT NULL,
    `event_no`      VARCHAR(32)   NULL COMMENT '来源事件流水',
    `recipient_id`  BIGINT        NOT NULL,
    `type`          VARCHAR(40)   NOT NULL,
    `title`         VARCHAR(200)  NOT NULL,
    `summary`       VARCHAR(500)  NULL,
    `biz_type`      VARCHAR(20)   NULL,
    `biz_no`        VARCHAR(32)   NULL,
    `round_no`      INT           NULL,
    `version`       INT           NULL,
    `created_at`    DATETIME      NOT NULL,
    `read_at`       DATETIME      NULL COMMENT '已读不等于业务办结',
    `push_status`   VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/ACCEPTED/FAILED',
    `push_attempts` INT           NOT NULL DEFAULT 0,
    `push_error`    VARCHAR(500)  NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_message_no` (`message_no`),
    UNIQUE KEY `uk_message_event` (`event_no`, `recipient_id`, `type`),
    KEY `idx_message_recipient` (`recipient_id`, `read_at`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '站内消息（同事件同接收人同类型唯一）';

CREATE TABLE IF NOT EXISTS `biz_todo` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `todo_no`     VARCHAR(32)  NOT NULL,
    `owner_id`    BIGINT       NOT NULL,
    `type`        VARCHAR(40)  NOT NULL,
    `biz_type`    VARCHAR(20)  NOT NULL,
    `biz_no`      VARCHAR(32)  NOT NULL,
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DONE/INVALID',
    `created_at`  DATETIME     NOT NULL,
    `closed_at`   DATETIME     NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_todo_no` (`todo_no`),
    UNIQUE KEY `uk_todo_owner` (`owner_id`, `type`, `biz_no`),
    KEY `idx_todo_owner` (`owner_id`, `status`, `created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '待办项（由任务状态更新，失效保留来源）';

CREATE TABLE IF NOT EXISTS `biz_sequence` (
    `seq_name`      VARCHAR(64) NOT NULL,
    `current_value` BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (`seq_name`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT '单号序列（Redis 不可用时的数据库兜底）';
