ALTER TABLE claim ADD COLUMN legacy_checklist boolean NOT NULL DEFAULT false,
  ADD COLUMN incident_type text, ADD COLUMN checklist_version text;
UPDATE claim SET legacy_checklist=true;
CREATE TABLE document_requirement (
  id uuid PRIMARY KEY, claim_id uuid NOT NULL REFERENCES claim, ordinal int NOT NULL,
  code text NOT NULL, title text NOT NULL, guidance text NOT NULL, required boolean NOT NULL,
  deferred boolean NOT NULL DEFAULT false, defer_reason text, waived boolean NOT NULL DEFAULT false, waiver_reason text,
  UNIQUE(claim_id,code), UNIQUE(claim_id,id)
);
INSERT INTO document_requirement(id,claim_id,ordinal,code,title,guidance,required)
 SELECT gen_random_uuid(),id,1,'OTHER','Other supporting documents','Additional evidence relevant to your claim.',false FROM claim;
ALTER TABLE attachment ADD COLUMN requirement_id uuid, ADD COLUMN review_status text NOT NULL DEFAULT 'PENDING'
  CHECK(review_status IN ('PENDING','ACCEPTED','REJECTED')), ADD COLUMN review_reason text,
  ADD COLUMN current boolean NOT NULL DEFAULT true, ADD COLUMN replaces_attachment_id uuid UNIQUE;
UPDATE attachment a SET requirement_id=r.id FROM document_requirement r WHERE r.claim_id=a.claim_id;
ALTER TABLE attachment ALTER COLUMN requirement_id SET NOT NULL,
  ADD FOREIGN KEY(claim_id,requirement_id) REFERENCES document_requirement(claim_id,id),
  ADD UNIQUE(claim_id,requirement_id,id),
  ADD FOREIGN KEY(claim_id,requirement_id,replaces_attachment_id) REFERENCES attachment(claim_id,requirement_id,id);
CREATE TABLE document_review (
  id uuid PRIMARY KEY, claim_id uuid NOT NULL, requirement_id uuid NOT NULL, attachment_id uuid NOT NULL,
  reviewer_id uuid NOT NULL REFERENCES app_user, decision text NOT NULL CHECK(decision IN ('ACCEPT','REJECT')),
  reason text, created_at timestamptz NOT NULL DEFAULT now(),
  FOREIGN KEY(claim_id,requirement_id,attachment_id) REFERENCES attachment(claim_id,requirement_id,id)
);
ALTER TABLE audit_event ADD COLUMN requirement_id uuid, ADD COLUMN attachment_id uuid,
  ADD FOREIGN KEY(claim_id,requirement_id) REFERENCES document_requirement(claim_id,id),
  ADD FOREIGN KEY(claim_id,requirement_id,attachment_id) REFERENCES attachment(claim_id,requirement_id,id);
CREATE VIEW document_requirement_state AS
 SELECT r.*, CASE WHEN waived THEN 'WAIVED'
  WHEN bool_or(a.review_status='REJECTED') THEN 'REJECTED'
  WHEN bool_or(a.review_status='PENDING') THEN 'PENDING'
  WHEN count(a.id)>0 THEN 'ACCEPTED'
  WHEN deferred THEN 'DEFERRED' ELSE 'NEEDED' END AS status
 FROM document_requirement r LEFT JOIN attachment a ON a.requirement_id=r.id AND a.current GROUP BY r.id;
