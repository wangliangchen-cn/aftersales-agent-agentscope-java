-- 管理员与普通买家分表；只赋予查看全部模拟业务数据的意图，不开放写操作。
INSERT INTO demo_admin (admin_id, display_name, access_scope, active)
VALUES ('ADMIN-001', '商城管理员', 'ALL_READ', TRUE);
