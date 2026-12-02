export type Role = "CLAIMANT" | "OFFICER" | "MANAGER";
export interface Actor {
  id: string;
  role: Role;
  teamId: string | null;
}
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
export interface ClaimSummary {
  id: string;
  reference: string;
  claimType: "MOTOR" | "PROPERTY";
  status: string;
  createdAt: string;
  updatedAt: string;
}
export interface Policy {
  id: string;
  policyNumber: string;
  claimType: "MOTOR" | "PROPERTY";
  currency: string;
  marketCode: string;
  coverageStart: string;
  coverageEnd: string;
  insuredAsset: string;
  coverageSummary: string;
}
export interface Claim extends ClaimSummary {
  version: number;
  policy: Policy;
  description: string;
  location: string;
  incidentAt: string;
  currency: string;
  estimatedAmount?: string | null;
  approvedAmount: string | null;
  decisionReason: string | null;
  assigneeId?: string | null;
  allowedActions: string[];
  nextAction: { actor: string; message: string };
  openInformationRequest: {
    id: string;
    question: string;
    requestedAt: string;
  } | null;
  payment: {
    status: string;
    amount: string;
    paymentReference: string | null;
    lastError?: string;
  } | null;
}
export interface Message {
  id: string;
  authorId: string;
  body: string;
  createdAt: string;
}
export interface Timeline {
  id: string;
  action: string;
  detail: string;
  createdAt: string;
}
export interface Attachment {
  id: string;
  originalName: string;
  mediaType: string;
  bytes: number;
  createdAt: string;
}
export interface Officer {
  id: string;
  displayName: string;
  primarySpecialism: string;
  capacity: number;
  activeClaims: number;
  capabilities: { claimType: string; readiness: string }[];
}
export interface Workload {
  statuses: { status: string; count: number; unassigned: number }[];
  officers?: Officer[];
}
export interface Exposure {
  currency: string;
  estimatedOutstanding: string;
  approvedUnpaid: string;
  unestimatedCount: number;
}
export interface Performance {
  approvedCount: number;
  rejectedCount: number;
  decidedCount: number;
  averageDecisionDurationHours: string | null;
}

export interface Requirement {
  code: string;
  title: string;
  guidance: string;
  required: boolean;
}
export interface ChecklistPreview {
  version: string;
  items: Requirement[];
}
export interface Evidence extends Attachment {
  current: boolean;
  reviewStatus: string;
  reviewReason: string | null;
  replacesAttachmentId: string | null;
}
export interface ChecklistItem extends Requirement {
  id: string;
  status: string;
  deferred: boolean;
  deferReason: string | null;
  waived: boolean;
  waiverReason: string | null;
  files: Evidence[];
  reviews: {
    id: string;
    attachmentId: string;
    decision: string;
    reason: string | null;
    reviewerName: string;
    createdAt: string;
  }[];
}
export interface Checklist {
  id: string;
  version: number;
  legacy: boolean;
  canReview: boolean;
  canDefer: boolean;
  approvalBlocked: boolean;
  requiredCount: number;
  acceptedCount: number;
  pic: { displayName: string } | null;
  items: ChecklistItem[];
  events: (Timeline & { requirementId: string; attachmentId: string | null })[];
}
