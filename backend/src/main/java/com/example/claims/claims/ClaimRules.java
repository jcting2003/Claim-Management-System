package com.example.claims.claims;

import com.example.claims.common.ApiException;
import java.util.Map;

public final class ClaimRules {
  private static final Map<String, String> NEXT =
      Map.of(
          "SUBMITTED:start-review",
          "UNDER_REVIEW",
          "UNDER_REVIEW:request-information",
          "INFORMATION_NEEDED",
          "INFORMATION_NEEDED:respond",
          "UNDER_REVIEW",
          "UNDER_REVIEW:approve",
          "APPROVED",
          "UNDER_REVIEW:reject",
          "REJECTED",
          "APPROVED:settle",
          "SETTLED");

  private ClaimRules() {}

  public static String next(String state, String action) {
    String next = NEXT.get(state + ":" + action);
    if (next == null)
      throw ApiException.conflict(
          "Action " + action + " is not allowed while claim is " + state + ".");
    return next;
  }

  public static boolean active(String status) {
    return java.util.Set.of("SUBMITTED", "UNDER_REVIEW", "INFORMATION_NEEDED").contains(status);
  }
}
