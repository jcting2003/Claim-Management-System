CREATE TABLE notification_read (
 user_id uuid NOT NULL REFERENCES app_user,
 source text NOT NULL CHECK(source IN ('MESSAGE','ACTIVITY')),
 event_id uuid NOT NULL,
 claim_id uuid NOT NULL REFERENCES claim ON DELETE CASCADE,
 read_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(user_id,source,event_id)
);
