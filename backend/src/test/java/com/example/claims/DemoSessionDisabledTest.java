package com.example.claims;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "claims.payments-enabled=false",
      "spring.flyway.default-schema=tests",
      "spring.datasource.hikari.connection-init-sql=SET search_path TO tests"
    })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DemoSessionDisabledTest {
  @Autowired MockMvc mvc;

  @Test
  void accountSelectionDoesNotExistOutsideLocalProfile() throws Exception {
    mvc.perform(
            post("/api/v1/demo/session")
                .with(csrf())
                .contentType("application/json")
                .content("{\"accountCode\":\"th.manager\"}"))
        .andExpect(status().isNotFound());
  }
}
