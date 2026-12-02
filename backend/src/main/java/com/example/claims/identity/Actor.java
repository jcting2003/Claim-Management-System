package com.example.claims.identity;

import com.example.claims.common.*;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

public record Actor(UUID id, String role, UUID teamId) {
  public boolean claimant() {
    return role.equals("CLAIMANT");
  }

  public boolean manager() {
    return role.equals("MANAGER");
  }

  public void require(String required) {
    if (!role.equals(required)) throw ApiException.forbidden();
  }

  @Component
  public static class Current {
    private final Data data;

    public Current(Data data) {
      this.data = data;
    }

    public Actor get() {
      var a = SecurityContextHolder.getContext().getAuthentication();
      if (a == null) throw new ApiException(401, "UNAUTHENTICATED", "Select a demo account.");
      var row =
          data.one(
              "select id,role,team_id from app_user where account_code=? and active=true",
              a.getName());
      return new Actor((UUID) row.get("id"), (String) row.get("role"), (UUID) row.get("team_id"));
    }
  }
}
