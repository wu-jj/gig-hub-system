-- 第四阶段统计与报表，基础 RBAC 初始化后执行。沿用原单权限，业务范围由服务端按当前岗位再次核验。
START TRANSACTION;
INSERT IGNORE INTO permission (id,name,permissions,parent_id) VALUES
    (100601,'调试统计查询','GET-/reports/workshops,POST-/reports/query',NULL),
    (100602,'维修与采购统计查询','GET-/reports/workshops,POST-/reports/query',NULL),
    (100603,'统计报表导出','POST-/reports/exports,GET-/reports/exports/*,GET-/reports/exports/*/file',NULL);

-- 管理员与车间主任可查三个业务域，维修主管不授予调试统计。领导督办角色不随之扩权。
INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM role r JOIN permission p ON (
    (r.id IN (10000,10001) AND p.id=100601 AND p.name='调试统计查询'
        AND p.permissions='GET-/reports/workshops,POST-/reports/query')
 OR (r.id IN (10000,10001,10002) AND p.id=100602 AND p.name='维修与采购统计查询'
        AND p.permissions='GET-/reports/workshops,POST-/reports/query')
 OR (r.id IN (10000,10001,10002) AND p.id=100603 AND p.name='统计报表导出'
        AND p.permissions='POST-/reports/exports,GET-/reports/exports/*,GET-/reports/exports/*/file')
)
LEFT JOIN role_permission rp ON rp.role_id=r.id AND rp.permission_id=p.id
WHERE rp.role_id IS NULL;
COMMIT;
