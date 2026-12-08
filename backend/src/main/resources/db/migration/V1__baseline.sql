-- 基线 schema：与引入 Flyway 前的 Hibernate 生成结构保持一致
CREATE TABLE IF NOT EXISTS dish (
    id integer PRIMARY KEY AUTOINCREMENT,
    available boolean NOT NULL,
    category varchar(255) NOT NULL CHECK (category IN ('RECOMMEND', 'HOT', 'STAPLE', 'DESSERT', 'DRINK')),
    description varchar(255),
    image_filename varchar(255),
    name varchar(255) NOT NULL,
    price numeric(19, 2) NOT NULL,
    portion_option varchar(255) CHECK (portion_option IN ('SMALL_ONLY', 'LARGE_ONLY', 'BOTH')),
    large_price numeric(19, 2)
);

CREATE TABLE IF NOT EXISTS orders (
    id integer PRIMARY KEY AUTOINCREMENT,
    amount numeric(19, 2) NOT NULL,
    created_at timestamp NOT NULL,
    customer_name varchar(255),
    diners integer NOT NULL,
    paid boolean NOT NULL,
    payment_attempt_id varchar(255),
    payment_expires_at timestamp NOT NULL,
    payment_method varchar(255) NOT NULL,
    payment_started_at timestamp,
    payment_status varchar(255) NOT NULL CHECK (payment_status IN ('UNPAID', 'PAYING', 'PAID', 'FAILED', 'EXPIRED')),
    remark varchar(255),
    status varchar(255) NOT NULL CHECK (status IN ('WAIT_PAY', 'PENDING', 'COOKING', 'COMPLETED', 'CANCELLED')),
    table_no integer NOT NULL,
    version bigint,
    idempotency_key varchar(255)
);

CREATE TABLE IF NOT EXISTS order_item (
    id integer PRIMARY KEY AUTOINCREMENT,
    dish_id bigint NOT NULL,
    dish_name varchar(255) NOT NULL,
    portion varchar(255) NOT NULL CHECK (portion IN ('SMALL', 'LARGE')),
    quantity integer NOT NULL,
    total_price numeric(19, 2) NOT NULL,
    unit_price numeric(19, 2) NOT NULL,
    order_id bigint NOT NULL
);

CREATE TABLE IF NOT EXISTS table_session (
    id integer PRIMARY KEY AUTOINCREMENT,
    table_no integer NOT NULL UNIQUE,
    token varchar(255) NOT NULL UNIQUE,
    qr_data_url TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_orders_idempotency_key ON orders (idempotency_key);
