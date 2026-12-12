-- 维修工单、人员排班与分级督办。MySQL 8，基础表和 RBAC 已存在时执行。
-- 增量添加列并保留旧单原始时间、操作人与验收结论。中断后可重复执行。
-- 执行前核对角色 10006、10007 和权限 100210 至 100218 的用途。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS org_reporting_line (
    id             BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id        BIGINT NOT NULL,
    leader_id      BIGINT NOT NULL,
    workshop_id    BIGINT NOT NULL,
    relation_type  VARCHAR(24) NOT NULL COMMENT '直属、代理或临时授权',
    effective_from DATETIME NOT NULL,
    effective_to   DATETIME NULL,
    status         VARCHAR(24) NOT NULL,
    CONSTRAINT chk_line_person CHECK (user_id <> leader_id),
    CONSTRAINT chk_line_period CHECK (effective_to IS NULL OR effective_from < effective_to),
    KEY idx_line_person (workshop_id, user_id, status, effective_from),
    KEY idx_line_leader (leader_id, status, workshop_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按车间和有效期确定汇报关系';

CREATE TABLE IF NOT EXISTS employee_shift_schedule (
    id                BIGINT PRIMARY KEY AUTO_INCREMENT,
    employee_id       BIGINT NOT NULL,
    workshop_id       BIGINT NOT NULL,
    shift_date        DATE NOT NULL COMMENT '按上班日归属，夜班结束时间可跨日',
    shift_type        VARCHAR(24) NOT NULL,
    start_at          DATETIME NOT NULL,
    end_at            DATETIME NOT NULL,
    duty_leader_id    BIGINT NOT NULL,
    attendance_status VARCHAR(24) NOT NULL,
    substitute_id     BIGINT NULL,
    CONSTRAINT chk_shift_period CHECK (end_at > start_at),
    UNIQUE KEY uk_shift_start (employee_id, start_at),
    KEY idx_shift_scope (workshop_id, shift_date, employee_id),
    KEY idx_shift_person (employee_id, start_at, end_at),
    KEY idx_shift_substitute (substitute_id, start_at, end_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='员工实际班次、当班负责人和代班人';

CREATE TABLE IF NOT EXISTS repair_assignment (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    repair_no        VARCHAR(32) NOT NULL,
    round_no         INT NOT NULL,
    assignment_no    INT NOT NULL COMMENT '单内递增，改派与增援各自保留记录',
    employee_id      BIGINT NOT NULL,
    participant_role VARCHAR(24) NOT NULL COMMENT '主修或协助',
    schedule_id      BIGINT NULL,
    assigned_by      BIGINT NOT NULL,
    assigned_at      DATETIME NOT NULL,
    receipt_status   VARCHAR(32) NOT NULL COMMENT '员工本人回执；领导代办单独留痕',
    responded_at     DATETIME NULL,
    started_at       DATETIME NULL,
    ended_at         DATETIME NULL,
    end_reason       VARCHAR(1000) NULL,
    status           VARCHAR(32) NOT NULL,
    UNIQUE KEY uk_repair_assignment (repair_no, assignment_no),
    KEY idx_assignment_employee (employee_id, status, repair_no),
    KEY idx_assignment_shift (schedule_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单历次派工、本人回应和参与时间段';

CREATE TABLE IF NOT EXISTS repair_exception (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    exception_no     VARCHAR(32) NOT NULL,
    repair_no        VARCHAR(32) NOT NULL,
    assignment_id    BIGINT NULL,
    exception_type   VARCHAR(40) NOT NULL,
    reported_by      BIGINT NULL COMMENT '系统触发时允许为空',
    reported_at      DATETIME NOT NULL,
    handler_id       BIGINT NULL,
    verified_reason  VARCHAR(1000) NULL,
    resolution_type  VARCHAR(40) NULL,
    resolution_note  VARCHAR(1000) NULL,
    resolved_by      BIGINT NULL,
    resolved_at      DATETIME NULL,
    status           VARCHAR(24) NOT NULL,
    UNIQUE KEY uk_repair_exception (exception_no),
    KEY idx_exception_order (repair_no, status, reported_at),
    KEY idx_exception_handler (handler_id, status, reported_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='异常、协助和交接的核实及处置';

CREATE TABLE IF NOT EXISTS workflow_deadline (
    id               BIGINT PRIMARY KEY AUTO_INCREMENT,
    biz_type         VARCHAR(20) NOT NULL,
    biz_no           VARCHAR(32) NOT NULL,
    source_id        BIGINT NOT NULL COMMENT '关联派工、异常或验收轮次',
    task_type        VARCHAR(48) NOT NULL,
    recipient_id     BIGINT NOT NULL,
    trigger_at       DATETIME NOT NULL,
    escalation_level INT NOT NULL DEFAULT 0,
    executed_at      DATETIME NULL,
    retry_count      INT NOT NULL DEFAULT 0,
    status           VARCHAR(24) NOT NULL,
    UNIQUE KEY uk_deadline_step (biz_type, biz_no, source_id, task_type, recipient_id, escalation_level, trigger_at),
    KEY idx_deadline_due (status, trigger_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='定时提醒、交接和超时升级任务';

-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，每表仅组合尚缺少的变更。
SELECT GROUP_CONCAT(definition ORDER BY seq SEPARATOR ', ') INTO @repair_changes
FROM (
    SELECT 1 seq, 'current_assignment_id' col, 'ADD COLUMN current_assignment_id BIGINT NULL' definition
    UNION ALL SELECT 2, 'current_handler_id', 'ADD COLUMN current_handler_id BIGINT NULL'
    UNION ALL SELECT 3, 'status_changed_at', 'ADD COLUMN status_changed_at DATETIME NULL'
    UNION ALL SELECT 4, 'escalation_level', 'ADD COLUMN escalation_level INT NOT NULL DEFAULT 0'
    UNION ALL SELECT 5, 'related_repair_no', 'ADD COLUMN related_repair_no VARCHAR(32) NULL'
    UNION ALL SELECT 6, 'assignee_id', 'MODIFY COLUMN assignee_id BIGINT NULL'
) changes
LEFT JOIN information_schema.columns c
  ON c.table_schema=DATABASE() AND c.table_name='repair_order' AND c.column_name=changes.col
WHERE c.column_name IS NULL OR (changes.col='assignee_id' AND c.is_nullable='NO');
SET @ddl = IFNULL(CONCAT('ALTER TABLE repair_order ', @repair_changes), 'DO 0');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

SET @init_receiver = NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
    AND table_name='purchase_order' AND column_name='current_receiver_id');
SET @ddl = IF(NOT @init_receiver, 'DO 0',
    'ALTER TABLE purchase_order ADD COLUMN current_receiver_id BIGINT NULL');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

-- 只有首次迁移的采购单才沿用原申请人，重跑不能把交接中的领用权还给离岗人员。
UPDATE purchase_order SET current_receiver_id=requester_id WHERE @init_receiver AND current_receiver_id IS NULL;

SELECT GROUP_CONCAT(definition SEPARATOR ', ') INTO @audit_changes
FROM (
    SELECT 'on_behalf_of_id' col, 'ADD COLUMN on_behalf_of_id BIGINT NULL' definition
    UNION ALL SELECT 'action_source', 'ADD COLUMN action_source VARCHAR(24) NULL'
) changes
LEFT JOIN information_schema.columns c
  ON c.table_schema=DATABASE() AND c.table_name='biz_event' AND c.column_name=changes.col
WHERE c.column_name IS NULL;
SET @ddl = IFNULL(CONCAT('ALTER TABLE biz_event ', @audit_changes), 'DO 0');
PREPARE migration FROM @ddl;
EXECUTE migration;
DEALLOCATE PREPARE migration;

-- 回填旧版未结工单。停写期间执行，批次、时限和主单指针同事务提交。
-- 旧版没有独立开工记录和人员班次，到岗照时间不能当作实际开工时间。
-- 仅为当前轮建立主修批次，返工沿用原承接关系，不复制首轮回执到返工轮。
START TRANSACTION;
-- 仅处理停写后本事务新增的批次。即使旧指针为空，也不接管已经存在的派工履历。
SELECT COALESCE(MAX(id), 0) INTO @previous_assignment_id FROM repair_assignment;
INSERT INTO repair_assignment
    (repair_no, round_no, assignment_no, employee_id, participant_role, assigned_by, assigned_at,
     receipt_status, responded_at, ended_at, end_reason, status)
SELECT o.repair_no, o.current_round_no, 1, o.assignee_id, 'MAIN',
       COALESCE(prev.confirm_by, o.dispatched_by), COALESCE(prev.confirm_at, o.dispatched_at),
       IF(o.current_round_no = 1 AND o.accepted_at IS NOT NULL, 'ACCEPTED', 'PENDING'),
       IF(o.current_round_no = 1, o.accepted_at, NULL),
       IF(o.status = 'WAIT_CONFIRM', COALESCE(r.confirm_requested_at, o.updated_time), NULL),
       IF(o.status = 'WAIT_CONFIRM', 'REQUEST_CONFIRM', NULL),
       CASE o.status WHEN 'WAIT_ACCEPT' THEN 'PENDING' WHEN 'WAIT_CONFIRM' THEN 'ENDED' ELSE 'ACTIVE' END
FROM repair_order o
JOIN repair_round r ON r.repair_no = o.repair_no AND r.round_no = o.current_round_no
LEFT JOIN repair_round prev ON prev.repair_no = o.repair_no AND prev.round_no = o.current_round_no - 1
                           AND prev.confirm_result = 'REWORK'
LEFT JOIN repair_assignment existing ON existing.repair_no = o.repair_no
WHERE o.status IN ('WAIT_ACCEPT','ACCEPTED','REPAIRING','REWORKING','PURCHASING','WAIT_CONFIRM')
  AND o.assignee_id IS NOT NULL AND o.current_assignment_id IS NULL AND o.status_changed_at IS NULL
  AND existing.id IS NULL;

-- 缺班次只提醒核对，不猜测下班时刻。旧待接单沿用原派出时刻计算 15/30 分钟。
-- 旧验收由全车间主任共同处理，不指定虚构经办人；以派出人为定位标识，交给定时任务重查当班负责人。
INSERT INTO workflow_deadline (biz_type, biz_no, source_id, task_type, recipient_id, trigger_at, status)
SELECT 'REPAIR', a.repair_no, IF(a.status = 'ENDED', a.round_no, a.id), t.task_type,
       IF(a.status = 'ENDED', o.dispatched_by, a.employee_id),
       DATE_ADD(COALESCE(a.ended_at, a.assigned_at), INTERVAL t.delay_minutes MINUTE), 'PENDING'
FROM repair_assignment a
JOIN repair_order o ON o.repair_no = a.repair_no
JOIN (
    SELECT 'PENDING' phase, 'MISSING_SHIFT' task_type, 0 delay_minutes
    UNION ALL SELECT 'ACTIVE', 'MISSING_SHIFT', 0
    UNION ALL SELECT 'PENDING', 'RECEIPT_REMINDER', 15
    UNION ALL SELECT 'PENDING', 'RECEIPT_TIMEOUT', 30
    UNION ALL SELECT 'ENDED', 'CONFIRM_TIMEOUT', 0
) t ON t.phase = a.status
WHERE a.id > @previous_assignment_id AND a.assignment_no = 1 AND a.participant_role = 'MAIN'
  AND o.current_assignment_id IS NULL AND o.status_changed_at IS NULL;

-- 旧版接单即进入维修中。本人已接、尚未到岗的首轮改为待开工，其余在办状态原样保留。
UPDATE repair_order o
JOIN repair_assignment a ON a.repair_no = o.repair_no AND a.round_no = o.current_round_no
JOIN repair_round r ON r.repair_no = o.repair_no AND r.round_no = o.current_round_no
SET o.current_assignment_id = a.id,
    o.status_changed_at = COALESCE(a.ended_at, o.updated_time, a.responded_at, a.assigned_at),
    o.status = IF(o.status = 'REPAIRING' AND a.responded_at IS NOT NULL AND r.started_at IS NULL,
                  'ACCEPTED', o.status)
WHERE a.id > @previous_assignment_id AND a.assignment_no = 1 AND a.participant_role = 'MAIN'
  AND o.current_assignment_id IS NULL AND o.status_changed_at IS NULL;
COMMIT;

-- 共用动作入口的权限在服务端按当前账号、组织范围、动作和工单版本再次判定。
START TRANSACTION;
INSERT IGNORE INTO role (id,name) VALUES (10006,'生产经理'),(10007,'厂长');
INSERT IGNORE INTO permission (id,name,permissions,parent_id) VALUES
    (100210,'维修员现场办理','POST-/repair/workflow/action',NULL),
    (100211,'工单协调及代办','POST-/repair/workflow/action',NULL),
    (100212,'跨车间增援审批','POST-/repair/workflow/action',NULL),
    (100213,'上级接管','POST-/repair/workflow/action',NULL),
    (100214,'维修协作人员查询','GET-/repair/workflow/candidates',NULL),
    (100215,'维修结论纠错','POST-/repair/workflow/action',NULL),
    (100216,'排班与汇报关系查询','GET-/workflow/people,GET-/workflow/shifts,GET-/workflow/lines,GET-/workflow/workshops',NULL),
    (100217,'维护排班','POST-/workflow/shifts,POST-/workflow/shifts/copy',NULL),
    (100218,'维护汇报关系','POST-/workflow/lines',NULL);

-- 已执行过第一版的数据库只补充同一权限下的可见车间查询。
UPDATE permission SET permissions=CONCAT(permissions,',GET-/workflow/workshops')
WHERE id=100216 AND permissions='GET-/workflow/people,GET-/workflow/shifts,GET-/workflow/lines';

-- 老库 role_permission 没有唯一键，按角色和权限联合查重，保留企业的其他授权。
INSERT INTO role_permission (role_id, permission_id)
SELECT roles.id, p.id
FROM role roles JOIN permission p ON (
    (roles.id=10000 AND p.id IN (100216,100217,100218))
 OR (roles.id=10001 AND p.id IN (100211,100212,100214,100216,100217))
 OR (roles.id=10005 AND p.id=100210)
 OR (roles.id IN (10006,10007) AND p.id IN
       (100001,100002,100008,100204,100207,100208,100211,100212,100213,100214,100215,
        100216,100217,100402,100501,100502,100503))
)
LEFT JOIN role_permission rp ON rp.role_id=roles.id AND rp.permission_id=p.id
WHERE rp.role_id IS NULL;
COMMIT;
