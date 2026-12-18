ALTER TABLE khqr_payment ADD COLUMN last_poll_at timestamptz;

CREATE TABLE bakong_request_budget (
    budget_day varchar(10) PRIMARY KEY,
    requests integer NOT NULL DEFAULT 0 CHECK (requests >= 0),
    blocked_until bigint NOT NULL DEFAULT 0,
    alerted integer NOT NULL DEFAULT 0 CHECK (alerted IN (0, 1))
);
