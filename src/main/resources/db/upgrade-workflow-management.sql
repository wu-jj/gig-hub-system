-- 第三阶段领导管理，须在 upgrade-repair-workflow.sql 之后执行。
-- 车间未维护时由服务端使用原时限，不预填行，不改写已登记的 workflow_deadline。
CREATE TABLE IF NOT EXISTS workflow_rule (
    workshop_id                  BIGINT NOT NULL COMMENT '所属车间',
    before_shift_minutes         INT NOT NULL DEFAULT 10 COMMENT '上班前提醒分钟数',
    receipt_reminder_minutes     INT NOT NULL DEFAULT 15 COMMENT '接单催办分钟数',
    receipt_timeout_minutes      INT NOT NULL DEFAULT 30 COMMENT '未回应上报分钟数',
    confirmation_timeout_minutes INT NOT NULL DEFAULT 30 COMMENT '首次待验收超时分钟数',
    escalation_minutes           INT NOT NULL DEFAULT 30 COMMENT '协调、审批及后续逐级上报分钟数',
    handover_minutes             INT NOT NULL DEFAULT 15 COMMENT '班末提前交接分钟数',
    version                      BIGINT NOT NULL DEFAULT 1 COMMENT '并发校验版本，零表示尚未维护',
    updated_by                   BIGINT NOT NULL COMMENT '最后修改人',
    updated_at                   DATETIME NOT NULL COMMENT '最后修改时间',
    PRIMARY KEY (workshop_id),
    CONSTRAINT chk_workflow_rule_window CHECK (before_shift_minutes BETWEEN 1 AND 180
        AND handover_minutes BETWEEN 1 AND 180),
    CONSTRAINT chk_workflow_rule_receipt CHECK (receipt_reminder_minutes >= 1
        AND receipt_reminder_minutes < receipt_timeout_minutes AND receipt_timeout_minutes <= 1440),
    CONSTRAINT chk_workflow_rule_escalation CHECK (confirmation_timeout_minutes BETWEEN 1 AND 1440
        AND escalation_minutes BETWEEN 1 AND 1440)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='车间维修流程计时规则';

START TRANSACTION;
INSERT IGNORE INTO permission (id,name,permissions,parent_id) VALUES
    (100219,'领导监控与流程规则查询','GET-/workflow/monitor,GET-/workflow/rules',NULL),
    (100220,'维护车间流程规则','POST-/workflow/rules',NULL);

-- 排班查询权限另行校验。仅对约定的权限路径授权，主任只读，不增补任何工单办理权限。
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM role r JOIN permission p ON (
    (r.id IN (10000,10001,10006,10007) AND p.id=100219
        AND p.permissions='GET-/workflow/monitor,GET-/workflow/rules')
 OR (r.id IN (10000,10006,10007) AND p.id=100220 AND p.permissions='POST-/workflow/rules')
)
LEFT JOIN role_permission rp ON rp.role_id=r.id AND rp.permission_id=p.id
WHERE rp.role_id IS NULL;
COMMIT;
