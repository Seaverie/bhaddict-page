CREATE TABLE notification_source (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    kind varchar(30) NOT NULL,
    source_id bigint NOT NULL,
    materialized boolean NOT NULL DEFAULT false,
    UNIQUE(kind,source_id)
);
CREATE INDEX notification_source_pending_idx ON notification_source(id) WHERE NOT materialized;

CREATE TABLE notification_delivery (
    id TEXT PRIMARY KEY,
    source_id bigint NOT NULL REFERENCES notification_source(id),
    channel varchar(12) NOT NULL CHECK(channel IN ('EMAIL','SMS','TELEGRAM')),
    recipient varchar(254) NOT NULL,
    subject varchar(160) NOT NULL,
    message text NOT NULL,
    state varchar(12) NOT NULL CHECK(state IN ('PENDING','SENT','FAILED')),
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at INTEGER NOT NULL,
    lease_id TEXT,
    lease_until INTEGER,
    sent_at INTEGER,
    UNIQUE(source_id,channel)
);
CREATE INDEX notification_delivery_due_idx ON notification_delivery(next_attempt_at,id) WHERE state = 'PENDING';

CREATE TRIGGER order_status_event_notification AFTER INSERT ON order_status_event
BEGIN
    INSERT INTO notification_source(kind,source_id) VALUES ('order_status_event',NEW.id);
END;
CREATE TRIGGER low_stock_event_notification AFTER INSERT ON low_stock_event
BEGIN
    INSERT INTO notification_source(kind,source_id) VALUES ('low_stock_event',NEW.id);
END;
CREATE TRIGGER operational_alert_notification AFTER INSERT ON operational_alert
BEGIN
    INSERT INTO notification_source(kind,source_id) VALUES ('operational_alert',NEW.id);
END;
