CREATE TABLE admin_control (id integer PRIMARY KEY CHECK(id = 1));
INSERT INTO admin_control(id) VALUES (1);

CREATE TABLE admin_audit (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id uuid NOT NULL REFERENCES account(id),
    request_id varchar(36) NOT NULL,
    method varchar(8) NOT NULL,
    route varchar(250) NOT NULL,
    phase varchar(12) NOT NULL CHECK(phase IN ('STARTED','COMPLETED')),
    http_status integer,
    created_at timestamptz NOT NULL
);
CREATE INDEX admin_audit_time_idx ON admin_audit(created_at DESC,id DESC);
