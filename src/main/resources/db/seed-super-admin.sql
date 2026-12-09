-- =====================================================================
-- 超级管理员账号（拥有现有全部权限）
-- 用途：初始化一个可登录的超级管理员账号，用于系统首启与全权限联调。
-- 授权口径：
--   1. 账号同时挂 6 个业务角色（10000-10005），其 permission 并集覆盖 permission 表全部行，
--      因此 URI 层（ApiAuthorizationManager）放行全部业务接口；
--   2. 服务层按 BizRole 判定岗位动作（接单、审批、采购、判定、主任确认等），
--      6 个角色齐全后不再因"仅 XX 可办理该动作"被拒；
--   3. 不改动 seed-rbac.sql 的任何角色-权限行，不新增角色，不使用通配授权。
-- 边界：单据归属约束仍然生效——只有"当前被派处理人"能办理对应动作，
--       该账号不能代办他人单据；ADMIN 身份只解除车间范围与读取范围限制。
-- 归属：绑定 workshop 表中 id 最小的车间（审批、主管、主任、派工类动作要求 workshop_id 非空）。
-- 幂等：账号已存在则跳过创建（不覆盖既有密码与资料）；角色关联按已存在关系去重，可重复执行。
-- 前置：需先执行 schema.sql 与 seed-rbac.sql（role 10000-10005 与 permission 全部行必须已存在）。
-- 安全：password 列为 BCrypt 哈希（与 BCryptPasswordEncoder 默认强度 10 一致），
--       明文密码不入库、不写入本文件，由管理员线下保管；项目当前没有改密接口。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 零、前置核对
--   期望：role_ready = 6、workshop_total >= 1；首次执行时 account_exists = 0。
--   role_ready < 6 说明 seed-rbac.sql 未执行；workshop_total = 0 说明没有车间，
--   继续执行不会创建账号（第二步的 guard 会给出提示）。
-- ---------------------------------------------------------------------
SELECT (SELECT COUNT(*) FROM `role` WHERE `ID` IN (10000, 10001, 10002, 10003, 10004, 10005)) AS role_ready,
       (SELECT COUNT(*) FROM `permission`)                                                    AS permission_total,
       (SELECT COUNT(*) FROM `workshop`)                                                      AS workshop_total,
       (SELECT COUNT(*) FROM `user` WHERE `username` = 'superadmin')                           AS account_exists;

-- ---------------------------------------------------------------------
-- 一、创建账号
--   账号不存在才插入；workshop 为空时不插入，避免产生无法办理岗位动作的半残账号。
-- ---------------------------------------------------------------------
SET @account_exists = (SELECT COUNT(*) FROM `user` WHERE `username` = 'superadmin');
SET @workshop_id    = (SELECT `id` FROM `workshop` ORDER BY `id` LIMIT 1);
SET @factory_id     = (SELECT `factory_id` FROM `workshop` WHERE `id` = @workshop_id);

INSERT INTO `user` (`username`, `password`, `email`, `nickname`, `avatar`, `enabled`, `deleted`,
                    `employee_no`, `display_name`, `factory_id`, `workshop_id`, `client_scope`,
                    `created_by`, `created_time`, `updated_by`, `updated_time`)
SELECT 'superadmin',
       '$2a$10$gn/XX6scDnIaoFoHcAqgPOxmAS/BcsdC/af4h3TBXbGfBefxFNDf2',
       'superadmin@local.invalid',
       '超级管理员',
       NULL,
       1,
       0,
       NULL,
       '超级管理员',
       @factory_id,
       @workshop_id,
       'BOTH',
       NULL,
       NOW(),
       NULL,
       NOW()
FROM DUAL
WHERE @account_exists = 0
  AND @workshop_id IS NOT NULL;

-- 执行结果提示：必须是 OK 才算创建成功。
SELECT IF(@account_exists > 0, 'SKIP: 账号已存在，未覆盖既有密码与资料',
          IF(@workshop_id IS NULL, 'ERROR: workshop 表为空，未创建账号，请先建工厂与车间',
             'OK: 账号已创建')) AS guard;

-- ---------------------------------------------------------------------
-- 二、挂载 6 个业务角色
--   用 LEFT JOIN 去重，避免重复执行产生重复关联行。
-- ---------------------------------------------------------------------
SET @uid = (SELECT `id` FROM `user` WHERE `username` = 'superadmin');

INSERT INTO `user_role` (`user_id`, `role_id`)
SELECT @uid, r.`ID`
FROM `role` r
LEFT JOIN `user_role` ur ON ur.`user_id` = @uid AND ur.`role_id` = r.`ID`
WHERE r.`ID` IN (10000, 10001, 10002, 10003, 10004, 10005)
  AND ur.`user_id` IS NULL
  AND @uid IS NOT NULL;

-- ---------------------------------------------------------------------
-- 三、结果核对
--   期望：role_count = 6、granted_count = permission_total（当前种子为 58）。
--   granted_count 少于 permission_total 说明库里还有未挂到这 6 个角色的权限，
--   需要补 seed-rbac.sql 或角色-权限行，不能靠通配授权兜底。
-- ---------------------------------------------------------------------
SELECT u.`id`, u.`username`, u.`display_name`, u.`factory_id`, u.`workshop_id`,
       u.`client_scope`, u.`enabled`, u.`deleted`, u.`created_time`,
       (SELECT COUNT(*) FROM `user_role` ur WHERE ur.`user_id` = u.`id`) AS role_count
FROM `user` u
WHERE u.`username` = 'superadmin';

SELECT (SELECT COUNT(*) FROM `permission`) AS permission_total,
       (SELECT COUNT(DISTINCT rp.`PERMISSION_ID`)
        FROM `user_role` ur
                 JOIN `ROLE_PERMISSION` rp ON rp.`ROLE_ID` = ur.`role_id`
        WHERE ur.`user_id` = @uid)        AS granted_count;

-- ---------------------------------------------------------------------
-- 附：后续改密（项目当前无改密接口，只能走 SQL）
--   把 <新密码的BCrypt哈希> 换成新的哈希后执行；哈希需与 BCryptPasswordEncoder 一致。
--   UPDATE `user` SET `password` = '<新密码的BCrypt哈希>', `updated_time` = NOW()
--   WHERE `username` = 'superadmin';
-- ---------------------------------------------------------------------
