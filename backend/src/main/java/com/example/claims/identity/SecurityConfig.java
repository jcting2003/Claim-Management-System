package com.example.claims.identity;

import com.example.claims.common.Data;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.*;

@Configuration
public class SecurityConfig {
  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService users(Data data) {
    return login -> {
      var rows =
          data.db.queryForList("select * from app_user where login=? and active=true", login);
      if (rows.isEmpty()) throw new UsernameNotFoundException("Unknown user");
      var r = rows.getFirst();
      return User.withUsername(login)
          .password((String) r.get("password_hash"))
          .roles((String) r.get("role"))
          .build();
    };
  }

  @Bean
  SecurityFilterChain security(HttpSecurity http) throws Exception {
    return http.csrf(
            c ->
                c.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/api/v1/auth/csrf",
                        "/api/v1/auth/login",
                        "/actuator/health",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .formLogin(
            f ->
                f.loginProcessingUrl("/api/v1/auth/login")
                    .successHandler(
                        (r, s, a) -> {
                          s.setContentType("application/json");
                          s.getWriter().write("{\"authenticated\":true}");
                        })
                    .failureHandler((r, s, e) -> problem(s, 401, "INVALID_CREDENTIALS")))
        .logout(
            l ->
                l.logoutUrl("/api/v1/auth/logout")
                    .logoutSuccessHandler((r, s, a) -> s.setStatus(204)))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint((r, s, x) -> problem(s, 401, "UNAUTHENTICATED"))
                    .accessDeniedHandler((r, s, x) -> problem(s, 403, "FORBIDDEN")))
        .build();
  }

  private void problem(jakarta.servlet.http.HttpServletResponse response, int status, String code)
      throws java.io.IOException {
    response.setStatus(status);
    response.setContentType("application/problem+json");
    response
        .getWriter()
        .write(
            "{\"type\":\"urn:claims:problem:authentication\",\"title\":\"Access denied\",\"status\":"
                + status
                + ",\"code\":\""
                + code
                + "\",\"detail\":\"Sign in and provide a valid CSRF token for writes.\"}");
  }
}
