package com.example.claims.common;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.*;

/** Explicit successful wire shapes, including customer and staff privacy boundaries. */
final class ResponseSchemas {
  private ResponseSchemas() {}

  static void register(Components c) {
    c.addSchemas(
        "ReplyNotification",
        object(
            fields(
                "id",
                uuid(),
                "source",
                new StringSchema()._enum(List.of("MESSAGE", "ACTIVITY")),
                "kind",
                new StringSchema()
                    ._enum(
                        List.of(
                            "MESSAGE",
                            "REQUEST_INFORMATION",
                            "RESPOND",
                            "DOCUMENT_UPLOADED",
                            "DOCUMENT_ACCEPTED",
                            "DOCUMENT_REJECTED",
                            "DOCUMENT_WAIVED",
                            "DOCUMENT_WAIVER_CLEARED")),
                "requirementId",
                uuid().nullable(true),
                "attachmentId",
                uuid().nullable(true),
                "claimId",
                uuid(),
                "reference",
                str(),
                "createdAt",
                date())));
    c.addSchemas("NotificationPage", page(ref("ReplyNotification")));
    Map<String, Schema> policy =
        fields(
            "id",
            uuid(),
            "policyNumber",
            str(),
            "claimantId",
            uuid(),
            "marketCode",
            str(),
            "claimType",
            str(),
            "currency",
            str(),
            "coverageStart",
            date(),
            "coverageEnd",
            date(),
            "insuredAsset",
            str(),
            "coverageSummary",
            str());
    c.addSchemas("Policy", object(policy));
    Map<String, Schema> payment =
        fields(
            "status",
            new StringSchema()._enum(List.of("PENDING", "COMPLETED")),
            "amount",
            decimal(),
            "currency",
            str(),
            "paymentReference",
            str().nullable(true),
            "completedAt",
            date().nullable(true));
    c.addSchemas("ClaimantPayment", object(payment));
    var staffPayment = new LinkedHashMap<>(payment);
    staffPayment.put("status", new StringSchema()._enum(List.of("PENDING", "FAILED", "COMPLETED")));
    staffPayment.put("lastError", str().nullable(true));
    c.addSchemas("StaffPayment", object(staffPayment));
    c.addSchemas(
        "OpenInformationRequest",
        object(fields("id", uuid(), "question", str(), "requestedAt", date())));
    var summary =
        fields(
            "id",
            uuid(),
            "reference",
            str(),
            "claimType",
            str(),
            "status",
            new StringSchema()
                ._enum(
                    List.of(
                        "SUBMITTED",
                        "UNDER_REVIEW",
                        "INFORMATION_NEEDED",
                        "APPROVED",
                        "REJECTED",
                        "SETTLED")),
            "createdAt",
            date(),
            "updatedAt",
            date());
    c.addSchemas("ClaimSummary", object(summary));
    var claimant = new LinkedHashMap<>(summary);
    claimant.putAll(
        fields(
            "policyId",
            uuid(),
            "claimantId",
            uuid(),
            "marketCode",
            str(),
            "currency",
            str(),
            "incidentAt",
            date(),
            "location",
            str(),
            "description",
            str(),
            "approvedAmount",
            decimal().nullable(true),
            "decisionReason",
            str().nullable(true),
            "decidedAt",
            date().nullable(true),
            "version",
            new IntegerSchema().format("int64"),
            "policy",
            ref("Policy"),
            "openInformationRequest",
            ref("OpenInformationRequest").nullable(true),
            "payment",
            ref("ClaimantPayment").nullable(true),
            "allowedActions",
            new ArraySchema().items(str()),
            "statusLabel",
            str(),
            "nextAction",
            object(fields("actor", str(), "message", str()))));
    c.addSchemas("ClaimantClaim", object(claimant));
    var staff = new LinkedHashMap<>(claimant);
    staff.putAll(
        fields(
            "estimatedAmount",
            decimal().nullable(true),
            "assigneeId",
            uuid().nullable(true),
            "teamId",
            uuid(),
            "decidedBy",
            uuid().nullable(true),
            "payment",
            ref("StaffPayment").nullable(true)));
    c.addSchemas("StaffClaim", object(staff));
    c.addSchemas(
        "ClaimDetail",
        new ComposedSchema().anyOf(List.of(ref("ClaimantClaim"), ref("StaffClaim"))));
    c.addSchemas("ClaimPage", page(ref("ClaimSummary")));
    c.addSchemas("PolicyPage", page(ref("Policy")));
    c.addSchemas(
        "MessageRecord",
        object(fields("id", uuid(), "authorId", uuid(), "body", str(), "createdAt", date())));
    c.addSchemas("MessagePage", page(ref("MessageRecord")));
    c.addSchemas(
        "TimelineEntry",
        object(fields("id", uuid(), "action", str(), "detail", str(), "createdAt", date())));
    c.addSchemas("TimelinePage", page(ref("TimelineEntry")));
    c.addSchemas(
        "Attachment",
        object(
            fields(
                "id",
                uuid(),
                "requirementId",
                uuid(),
                "reviewStatus",
                str(),
                "reviewReason",
                str().nullable(true),
                "current",
                new BooleanSchema(),
                "replacesAttachmentId",
                uuid().nullable(true),
                "originalName",
                str(),
                "mediaType",
                str(),
                "bytes",
                new IntegerSchema().format("int64"),
                "createdAt",
                date())));
    c.addSchemas(
        "UploadResult",
        new ComposedSchema()
            .allOf(
                List.of(
                    ref("Attachment"),
                    object(fields("claimVersion", new IntegerSchema().format("int64"))))));
    c.addSchemas(
        "DocumentReview",
        object(
            fields(
                "id",
                uuid(),
                "attachmentId",
                uuid(),
                "decision",
                str(),
                "reason",
                str().nullable(true),
                "reviewerName",
                str(),
                "createdAt",
                date())));
    c.addSchemas(
        "DocumentEvent",
        object(
            fields(
                "id",
                uuid(),
                "action",
                str(),
                "detail",
                str(),
                "createdAt",
                date(),
                "requirementId",
                uuid(),
                "attachmentId",
                uuid().nullable(true))));
    c.addSchemas(
        "ChecklistItem",
        object(
            fields(
                "id",
                uuid(),
                "code",
                str(),
                "title",
                str(),
                "guidance",
                str(),
                "required",
                new BooleanSchema(),
                "status",
                str(),
                "deferred",
                new BooleanSchema(),
                "deferReason",
                str().nullable(true),
                "waived",
                new BooleanSchema(),
                "waiverReason",
                str().nullable(true),
                "files",
                new ArraySchema().items(ref("Attachment")),
                "reviews",
                new ArraySchema().items(ref("DocumentReview")))));
    c.addSchemas(
        "DocumentChecklist",
        object(
            fields(
                "id",
                uuid(),
                "version",
                new IntegerSchema(),
                "legacy",
                new BooleanSchema(),
                "canReview",
                new BooleanSchema(),
                "canDefer",
                new BooleanSchema(),
                "approvalBlocked",
                new BooleanSchema(),
                "requiredCount",
                new IntegerSchema(),
                "acceptedCount",
                new IntegerSchema(),
                "pic",
                object(fields("displayName", str())).nullable(true),
                "items",
                new ArraySchema().items(ref("ChecklistItem")),
                "events",
                new ArraySchema().items(ref("DocumentEvent")))));
    c.addSchemas("AttachmentPage", page(ref("Attachment")));
    c.addSchemas(
        "Performance",
        object(
            fields(
                "approvedCount",
                new IntegerSchema(),
                "rejectedCount",
                new IntegerSchema(),
                "decidedCount",
                new IntegerSchema(),
                "averageDecisionDurationHours",
                decimal().nullable(true))));
    c.addSchemas(
        "Exposure",
        object(
            fields(
                "currency",
                str(),
                "estimatedOutstanding",
                decimal(),
                "approvedUnpaid",
                decimal(),
                "unestimatedCount",
                new IntegerSchema())));
  }

  static void apply(String path, PathItem.HttpMethod method, Operation op) {
    Schema schema = null;
    String code = "200";
    if (path.equals("/api/v1/claims")) {
      schema = method == PathItem.HttpMethod.GET ? ref("ClaimPage") : ref("ClaimantClaim");
      if (method == PathItem.HttpMethod.POST) code = "201";
    } else if (path.matches("/api/v1/claims/\\{[^}]+}"))
      schema = new ComposedSchema().anyOf(List.of(ref("ClaimantClaim"), ref("StaffClaim")));
    else if (path.endsWith("/messages") || path.endsWith("/internal-notes")) {
      schema = ref(method == PathItem.HttpMethod.GET ? "MessagePage" : "MessageRecord");
      if (method == PathItem.HttpMethod.POST) code = "201";
    } else if (path.endsWith("/attachments")) {
      schema = ref(method == PathItem.HttpMethod.GET ? "AttachmentPage" : "UploadResult");
      if (method == PathItem.HttpMethod.POST) code = "201";
    } else if (path.endsWith("/timeline")) schema = ref("TimelinePage");
    else if (path.startsWith("/api/v1/policies/") && path.endsWith("/document-checklist")) return;
    else if (path.contains("/document-checklist") || path.endsWith("/review"))
      schema = ref("DocumentChecklist");
    else if (path.startsWith("/api/v1/claims/")
        && Set.of(PathItem.HttpMethod.POST, PathItem.HttpMethod.PUT).contains(method))
      schema = ref(path.endsWith("/response") ? "ClaimantClaim" : "StaffClaim");
    else if (path.equals("/api/v1/notifications")) schema = ref("NotificationPage");
    else if (path.equals("/api/v1/policies")) schema = ref("PolicyPage");
    else if (path.startsWith("/api/v1/policies/")) schema = ref("Policy");
    else if (path.endsWith("/performance")) schema = ref("Performance");
    else if (path.endsWith("/exposure")) schema = new ArraySchema().items(ref("Exposure"));
    if (schema != null)
      op.getResponses()
          .addApiResponse(
              code,
              new ApiResponse()
                  .description(
                      "Successful response. Claimants receive public fields; authorised staff receive staff fields.")
                  .content(
                      new Content()
                          .addMediaType("application/json", new MediaType().schema(schema))));
  }

  private static Schema ref(String name) {
    return new Schema<>().$ref("#/components/schemas/" + name);
  }

  private static Schema str() {
    return new StringSchema();
  }

  private static Schema uuid() {
    return new StringSchema().format("uuid");
  }

  private static Schema date() {
    return new StringSchema().format("date-time");
  }

  private static Schema decimal() {
    return new StringSchema().description("Decimal string; not a JSON floating-point number.");
  }

  private static ObjectSchema object(Map<String, Schema> properties) {
    var result = new ObjectSchema();
    result.setProperties(properties);
    return result;
  }

  private static Map<String, Schema> fields(Object... entries) {
    Map<String, Schema> result = new LinkedHashMap<>();
    for (int i = 0; i < entries.length; i += 2)
      result.put((String) entries[i], (Schema) entries[i + 1]);
    return result;
  }

  private static Schema page(Schema item) {
    return object(
        fields(
            "items",
            new ArraySchema().items(item),
            "page",
            new IntegerSchema(),
            "size",
            new IntegerSchema(),
            "totalElements",
            new IntegerSchema().format("int64"),
            "totalPages",
            new IntegerSchema().format("int64")));
  }
}
