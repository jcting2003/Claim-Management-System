package com.example.claims;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "claims.payments-enabled=false",
      "spring.flyway.default-schema=tests",
      "spring.datasource.hikari.connection-init-sql=SET search_path TO tests"
    })
@AutoConfigureMockMvc
@ActiveProfiles("local")
class DemoSessionIntegrationTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;

  @Test
  void selectionPersistsIdentityAndSwitchingKeepsPermissionsScoped() throws Exception {
    mvc.perform(get("/api/v1/policies")).andExpect(status().isUnauthorized());
    var initial = new MockHttpSession();
    var initialId = initial.getId();
    var result =
        mvc.perform(
                post("/api/v1/demo/session")
                    .session(initial)
                    .with(csrf())
                    .contentType("application/json")
                    .content("{\"accountCode\":\"th.claimant\",\"role\":\"MANAGER\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value("CLAIMANT"))
            .andReturn();
    var session = (MockHttpSession) result.getRequest().getSession(false);
    assertThat(session.getId()).isNotEqualTo(initialId);
    mvc.perform(get("/api/v1/policies").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2));
    mvc.perform(get("/api/v1/teams/me/officers").session(session))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/policies/" + com.example.claims.identity.DemoData.id("hk-MOTOR"))
                .session(session))
        .andExpect(status().isNotFound());
    var switched =
        mvc.perform(
                post("/api/v1/demo/session")
                    .session(session)
                    .with(csrf())
                    .contentType("application/json")
                    .content("{\"accountCode\":\"th.other\"}"))
            .andExpect(status().isOk())
            .andReturn();
    var other = (MockHttpSession) switched.getRequest().getSession(false);
    mvc.perform(get("/api/v1/policies").session(other))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(post("/api/v1/claims").session(other).contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void selectionRequiresCsrfAndRejectsInvalidOrInactiveAccounts() throws Exception {
    mvc.perform(
            post("/api/v1/demo/session")
                .contentType("application/json")
                .content("{\"accountCode\":\"th.claimant\"}"))
        .andExpect(status().isForbidden());
    for (String account : new String[] {"unknown", "", "th.admin"}) {
      mvc.perform(
              post("/api/v1/demo/session")
                  .with(csrf())
                  .contentType("application/json")
                  .content("{\"accountCode\":\"" + account + "\"}"))
          .andExpect(status().isUnprocessableEntity());
    }
    db.update(
        "update app_user set active=false where id=?",
        com.example.claims.identity.DemoData.id("th.other"));
    try {
      mvc.perform(
              post("/api/v1/demo/session")
                  .with(csrf())
                  .contentType("application/json")
                  .content("{\"accountCode\":\"th.other\"}"))
          .andExpect(status().isUnprocessableEntity());
    } finally {
      db.update(
          "update app_user set active=true where id=?",
          com.example.claims.identity.DemoData.id("th.other"));
    }
  }
}
