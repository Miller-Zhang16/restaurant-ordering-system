-- 后台账号与登录日志：支持多账号、角色与登录失败锁定
CREATE TABLE IF NOT EXISTS admin_user (
    id integer PRIMARY KEY AUTOINCREMENT,
    username varchar(64) NOT NULL,
    password varchar(255) NOT NULL,
    display_name varchar(64),
    role varchar(20) NOT NULL DEFAULT 'ADMIN',
    enabled boolean NOT NULL DEFAULT 1,
    failed_attempts integer NOT NULL DEFAULT 0,
    locked_until timestamp,
    last_login_at timestamp,
    created_at timestamp NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_admin_user_username ON admin_user (username);

CREATE TABLE IF NOT EXISTS admin_login_log (
    id integer PRIMARY KEY AUTOINCREMENT,
    username varchar(64),
    success boolean NOT NULL,
    ip varchar(64),
    message varchar(255),
    created_at timestamp NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_admin_login_log_created_at ON admin_login_log (created_at);
