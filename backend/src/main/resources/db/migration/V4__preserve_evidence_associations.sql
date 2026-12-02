CREATE TABLE information_request_attachment (
    request_id uuid NOT NULL REFERENCES information_request,
    attachment_id uuid NOT NULL REFERENCES attachment,
    PRIMARY KEY(request_id, attachment_id)
);
INSERT INTO information_request_attachment(request_id,attachment_id)
SELECT request_id,id FROM attachment WHERE request_id IS NOT NULL;
CREATE INDEX request_attachment_lookup ON information_request_attachment(attachment_id);
