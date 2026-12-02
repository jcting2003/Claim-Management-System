package com.example.claims.identity;

import com.example.claims.common.ApiException;
import com.example.claims.common.Data;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("local")
@RequestMapping("/api/v1/demo")
public class DemoSessionController {
  private final Data data;
  private final HttpSessionSecurityContextRepository contexts;
  private final CookieCsrfTokenRepository tokens;

  public DemoSessionController(
      Data data, HttpSessionSecurityContextRepository contexts, CookieCsrfTokenRepository tokens) {
    this.data = data;
    this.contexts = contexts;
    this.tokens = tokens;
  }

  public record Selection(String accountCode) {}

  @PostMapping("/session")
  @Operation(
      summary = "Select a local demo account",
      description =
          "Local profile only. Supply accountCode, such as th.claimant. Keep cookies and refresh /auth/csrf after selection. Roles and scope come from seeded server records.")
  public Actor select(
      @RequestBody Selection selection, HttpServletRequest request, HttpServletResponse response) {
    String code = selection.accountCode();
    if (code == null
        || !code.matches("(hk|id|nz|kr|tw|th)\\.(claimant|other|motor|property|trainee|manager)"))
      throw ApiException.invalid("Choose an available demo account.");
    var rows =
        data.db.queryForList(
            "select id,role,team_id from app_user where account_code=? and id=? and active=true",
            code,
            DemoData.id(code));
    if (rows.isEmpty()) throw ApiException.invalid("Choose an available demo account.");
    var row = rows.getFirst();
    var actor =
        new Actor((UUID) row.get("id"), (String) row.get("role"), (UUID) row.get("team_id"));
    // Explicit demo impersonation, never a production identity provider.
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        new PreAuthenticatedAuthenticationToken(
            code, null, List.of(new SimpleGrantedAuthority("ROLE_" + actor.role()))));
    var previous = request.getSession(false);
    if (previous != null) previous.invalidate();
    request.getSession(true);
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
    tokens.saveToken(null, request, response);
    return actor;
  }
}
