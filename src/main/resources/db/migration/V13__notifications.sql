CREATE TABLE notification_source (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind varchar(30) NOT NULL,
    source_id bigint NOT NULL,
    materialized boolean NOT NULL DEFAULT false,
    UNIQUE(kind,source_id)
);
CREATE INDEX notification_source_pending_idx ON notification_source(id) WHERE NOT materialized;

CREATE TABLE notification_delivery (
    id uuid PRIMARY KEY,
    source_id bigint NOT NULL REFERENCES notification_source(id),
    channel varchar(12) NOT NULL CHECK(channel IN ('EMAIL','SMS','TELEGRAM')),
    recipient varchar(254) NOT NULL,
    subject varchar(160) NOT NULL,
    message text NOT NULL,
    state varchar(12) NOT NULL CHECK(state IN ('PENDING','SENT','FAILED')),
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    lease_id uuid,
    lease_until timestamptz,
    sent_at timestamptz,
    UNIQUE(source_id,channel)
);
CREATE INDEX notification_delivery_due_idx ON notification_delivery(next_attempt_at,id) WHERE state = 'PENDING';

CREATE FUNCTION record_notification_source() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO notification_source(kind,source_id) VALUES (TG_TABLE_NAME,NEW.id);
    RETURN NEW;
END;
$$;
CREATE TRIGGER order_status_event_notification AFTER INSERT ON order_status_event FOR EACH ROW EXECUTE FUNCTION record_notification_source();
CREATE TRIGGER low_stock_event_notification AFTER INSERT ON low_stock_event FOR EACH ROW EXECUTE FUNCTION record_notification_source();
CREATE TRIGGER operational_alert_notification AFTER INSERT ON operational_alert FOR EACH ROW EXECUTE FUNCTION record_notification_source();
