package com.example.claims.attachments;

import java.util.*;

public record DocumentChecklist(
    UUID id,
    long version,
    boolean legacy,
    boolean canReview,
    boolean canDefer,
    boolean approvalBlocked,
    int requiredCount,
    int acceptedCount,
    Pic pic,
    List<Item> items,
    List<Event> events) {
  public record Pic(String displayName) {}

  public record Item(
      UUID id,
      String code,
      String title,
      String guidance,
      boolean required,
      String status,
      boolean deferred,
      String deferReason,
      boolean waived,
      String waiverReason,
      List<File> files,
      List<Review> reviews) {}

  public record File(
      UUID id,
      String originalName,
      String mediaType,
      long bytes,
      String createdAt,
      UUID requirementId,
      String reviewStatus,
      String reviewReason,
      boolean current,
      UUID replacesAttachmentId) {}

  public record Review(
      UUID id,
      UUID attachmentId,
      String decision,
      String reason,
      String reviewerName,
      String createdAt) {}

  public record Event(
      UUID id,
      String action,
      String detail,
      String createdAt,
      UUID requirementId,
      UUID attachmentId) {}
}
