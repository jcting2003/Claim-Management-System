package com.example.claims;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.claims.identity.DemoData;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;

@SpringBootTest(
    properties = {
      "claims.payments-enabled=false",
      "spring.flyway.default-schema=tests",
      "spring.datasource.hikari.connection-init-sql=SET search_path TO tests"
    })
@AutoConfigureMockMvc
@ActiveProfiles("local")
class BackendIntegrationTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate db;
  @Autowired com.example.claims.payments.PaymentResults paymentResults;
  @Autowired com.example.claims.claims.ClaimService claimService;
  @Autowired com.example.claims.assignment.AssignmentService assignmentService;

  @BeforeEach
  void reset() {
    db.execute(
        "truncate attachment,message,information_request,audit_event,processed_event,outbox_event,payment_request,idempotency_record,claim cascade");
    db.update("update officer_profile set capacity=5,last_assigned_at=null");
  }

  @Test
  void replyNotificationsArePrivateAndReadStateBelongsToEachUser() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    JsonNode message =
        json.readTree(
            mvc.perform(
                    post("/api/v1/claims/" + id + "/messages")
                        .with(user("th.claimant"))
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"body\":\"A question about my claim\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
    for (String login : List.of("th.claimant", "th.other", "th.property", "hk.manager")) {
      mvc.perform(get("/api/v1/notifications").with(user(login)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.totalElements").value(0));
    }
    mvc.perform(get("/api/v1/notifications").with(user("th.motor")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].claimId").value(id));
    String read = "/api/v1/notifications/MESSAGE/" + message.get("id").asText() + "/read";
    mvc.perform(post(read).with(user("hk.manager")).with(csrf())).andExpect(status().isNotFound());
    mvc.perform(post(read).with(user("th.motor"))).andExpect(status().isForbidden());
    for (int i = 0; i < 2; i++)
      mvc.perform(post(read).with(user("th.motor")).with(csrf())).andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/notifications").with(user("th.motor")))
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(get("/api/v1/notifications").with(user("th.manager")))
        .andExpect(jsonPath("$.totalElements").value(1));
    mvc.perform(
            post("/api/v1/claims/" + id + "/internal-notes")
                .with(user("th.motor"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"body\":\"Private assessment\"}"))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/v1/notifications").with(user("th.claimant")))
        .andExpect(jsonPath("$.totalElements").value(0));
    mvc.perform(
            post("/api/v1/claims/" + id + "/messages")
                .with(user("th.motor"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"body\":\"We received your question\"}"))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/v1/notifications").with(user("th.claimant")))
        .andExpect(jsonPath("$.totalElements").value(1));
  }

  @Test
  void informationRequestsAndResponsesAppearAsNotifications() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    command(id, "start-review", "th.motor", 0, "{}");
    JsonNode waiting =
        command(
            id,
            "information-requests",
            "th.motor",
            1,
            "{\"question\":\"Please confirm the incident\"}");
    JsonNode notifications =
        json.readTree(
            mvc.perform(get("/api/v1/notifications").with(user("th.claimant")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].kind").value("REQUEST_INFORMATION"))
                .andReturn()
                .getResponse()
                .getContentAsString());
    String event = notifications.get("items").get(0).get("id").asText();
    mvc.perform(
            post("/api/v1/notifications/ACTIVITY/" + event + "/read")
                .with(user("th.claimant"))
                .with(csrf()))
        .andExpect(status().isNoContent());
    command(
        id,
        "information-requests/"
            + waiting.get("openInformationRequest").get("id").asText()
            + "/response",
        "th.claimant",
        2,
        "{\"response\":\"Confirmed\",\"attachmentIds\":[]}");
    mvc.perform(get("/api/v1/notifications").with(user("th.motor")))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].kind").value("RESPOND"));
    mvc.perform(get("/api/v1/notifications").with(user("th.claimant")))
        .andExpect(jsonPath("$.totalElements").value(0));
  }

  @Test
  void viewingConversationMarksOnlyDisplayedRepliesRead() throws Exception {
    String claim = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    List<String> ids = new ArrayList<>();
    for (int i = 0; i < 2; i++)
      ids.add(
          json.readTree(
                  mvc.perform(
                          post("/api/v1/claims/" + claim + "/messages")
                              .with(user("th.motor"))
                              .with(csrf())
                              .contentType("application/json")
                              .content("{\"body\":\"Update\"}"))
                      .andExpect(status().isCreated())
                      .andReturn()
                      .getResponse()
                      .getContentAsString())
              .get("id")
              .asText());
    String body =
        json.writeValueAsString(
            Map.of("claimId", claim, "source", "MESSAGE", "ids", List.of(ids.get(0))));
    mvc.perform(
            post("/api/v1/notifications/seen")
                .with(user("th.other"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/notifications/seen")
                .with(user("th.claimant"))
                .with(csrf())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/notifications").with(user("th.claimant")))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.items[0].id").value(ids.get(1)));
  }

  @Test
  void sessionCsrfAndPolicyOwnership() throws Exception {
    mvc.perform(get("/api/v1/policies")).andExpect(status().isUnauthorized());
    mvc.perform(formLogin("/api/v1/auth/login").user("th.claimant").password("DemoPass123!"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/policies").with(user("th.claimant")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(2));
    mvc.perform(get("/api/v1/policies/" + DemoData.id("hk-MOTOR")).with(user("th.claimant")))
        .andExpect(status().isNotFound());
    mvc.perform(
            post("/api/v1/claims")
                .with(user("th.claimant"))
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void submissionRetriesAndForeignPolicyAreSafe() throws Exception {
    String key = UUID.randomUUID().toString();
    JsonNode first = create(key, "th-MOTOR");
    JsonNode repeated = create(key, "th-MOTOR");
    assertThat(first.get("id")).isEqualTo(repeated.get("id"));
    assertThat(db.queryForObject("select count(*) from claim", Integer.class)).isEqualTo(1);
    mvc.perform(
            post("/api/v1/claims")
                .with(user("th.claimant"))
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json")
                .content(submission("hk-MOTOR")))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/claims/" + first.get("id").asText()).with(user("th.other")))
        .andExpect(status().isNotFound());
  }

  @Test
  void lifecycleAndPrivateDataAndStaleWrites() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    JsonNode reviewed = command(id, "start-review", "th.motor", 0, "{}");
    assertThat(reviewed.get("status").asText()).isEqualTo("UNDER_REVIEW");
    mvc.perform(
            post("/api/v1/claims/" + id + "/approve")
                .with(user("th.motor"))
                .with(csrf())
                .header("If-Match", "\"0\"")
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json")
                .content("{\"approvedAmount\":\"100\",\"explanation\":\"Valid\"}"))
        .andExpect(status().isPreconditionFailed());
    JsonNode waiting =
        command(
            id,
            "information-requests",
            "th.motor",
            1,
            "{\"question\":\"Please supply the repair report.\"}");
    assertThat(waiting.get("status").asText()).isEqualTo("INFORMATION_NEEDED");
    String request = waiting.get("openInformationRequest").get("id").asText();
    command(
        id,
        "information-requests/" + request + "/response",
        "th.claimant",
        2,
        "{\"response\":\"The garage confirms the damage.\",\"attachmentIds\":[]}");
    JsonNode approved =
        command(
            id,
            "approve",
            "th.motor",
            3,
            "{\"approvedAmount\":\"38000.00\",\"explanation\":\"Covered repair costs.\"}");
    assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
    assertThat(db.queryForObject("select count(*) from outbox_event", Integer.class)).isEqualTo(1);
    String claimant =
        mvc.perform(get("/api/v1/claims/" + id).with(user("th.claimant")))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(claimant).doesNotContain("estimatedAmount", "assigneeId", "lastError");
  }

  @Test
  void assignmentUsesQualifiedOverflowAndNeverTrainees() throws Exception {
    db.update("update officer_profile set capacity=0 where user_id=?", DemoData.id("th.motor"));
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    assertThat(
            db.queryForObject(
                "select assignee_id from claim where id=?", UUID.class, UUID.fromString(id)))
        .isEqualTo(DemoData.id("th.property"));
  }

  @Test
  void managersCanReassignButCannotRemoveAnActiveCapability() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    mvc.perform(
            put("/api/v1/teams/me/officers/" + DemoData.id("th.motor") + "/capabilities/MOTOR")
                .with(user("th.manager"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"readiness\":\"IN_TRAINING\",\"reason\":\"Retraining\"}"))
        .andExpect(status().isConflict());
    command(
        id,
        "reassign",
        "th.manager",
        0,
        json.writeValueAsString(
            Map.of("officerId", DemoData.id("th.property"), "reason", "Workload adjustment")));
    assertThat(
            db.queryForObject(
                "select assignee_id from claim where id=?", UUID.class, UUID.fromString(id)))
        .isEqualTo(DemoData.id("th.property"));
    mvc.perform(get("/api/v1/claims/" + id).with(user("hk.manager")))
        .andExpect(status().isNotFound());
  }

  @Test
  void messagesEvidenceAndReportingStayScoped() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    mvc.perform(
            post("/api/v1/claims/" + id + "/internal-notes")
                .with(user("th.motor"))
                .with(csrf())
                .contentType("application/json")
                .content("{\"body\":\"Internal assessment only\"}"))
        .andExpect(status().isCreated());
    mvc.perform(get("/api/v1/claims/" + id + "/internal-notes").with(user("th.claimant")))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/claims/" + id + "/messages").with(user("th.claimant")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "report.pdf", "application/pdf", "%PDF-1.4\n demo evidence".getBytes());
    JsonNode uploaded =
        json.readTree(
            mvc.perform(
                    multipart("/api/v1/claims/" + id + "/attachments")
                        .file(file)
                        .param(
                            "requirementId",
                            db.queryForObject(
                                    "select id from document_requirement where claim_id=? and code='OTHER'",
                                    UUID.class,
                                    UUID.fromString(id))
                                .toString())
                        .header(
                            "If-Match",
                            "\""
                                + db.queryForObject(
                                    "select version from claim where id=?",
                                    Long.class,
                                    UUID.fromString(id))
                                + "\"")
                        .header("Idempotency-Key", UUID.randomUUID())
                        .with(user("th.claimant"))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
    mvc.perform(
            get("/api/v1/claims/" + id + "/attachments/" + uploaded.get("id").asText() + "/content")
                .with(user("th.other")))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/teams/me/exposure").with(user("th.manager")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].unestimatedCount").value(1));
    mvc.perform(get("/api/v1/teams/me/performance").with(user("th.manager")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.decidedCount").value(0));
  }

  @Test
  void duplicateAndOutOfOrderPaymentResultsDoNotCorruptSettlement() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    command(id, "start-review", "th.motor", 0, "{}");
    command(
        id,
        "approve",
        "th.motor",
        1,
        "{\"approvedAmount\":\"100.00\",\"explanation\":\"Approved\"}");
    var event =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.readTree(
                db.queryForObject("select payload::text from outbox_event", String.class));
    event.put("eventId", UUID.randomUUID().toString());
    event.put("eventType", "PaymentCompleted");
    var payload = (com.fasterxml.jackson.databind.node.ObjectNode) event.get("payload");
    payload.put("paymentReference", "DEMO-PAY-1");
    payload.put("completedAt", java.time.Instant.now().toString());
    paymentResults.accept(event.toString());
    paymentResults.accept(event.toString());
    event.put("eventId", UUID.randomUUID().toString());
    paymentResults.accept(event.toString());
    event.put("eventId", UUID.randomUUID().toString());
    event.put("eventType", "PaymentFailed");
    payload.put("failureCode", "LATE_FAILURE");
    paymentResults.accept(event.toString());
    assertThat(
            db.queryForObject(
                "select status from claim where id=?", String.class, UUID.fromString(id)))
        .isEqualTo("SETTLED");
    assertThat(
            db.queryForObject(
                "select count(*) from audit_event where action='SETTLED'", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void mismatchedPaymentCannotSettleClaim() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    command(id, "start-review", "th.motor", 0, "{}");
    command(
        id,
        "approve",
        "th.motor",
        1,
        "{\"approvedAmount\":\"100.00\",\"explanation\":\"Approved\"}");
    var event =
        (com.fasterxml.jackson.databind.node.ObjectNode)
            json.readTree(
                db.queryForObject("select payload::text from outbox_event", String.class));
    event.put("eventId", UUID.randomUUID().toString());
    event.put("eventType", "PaymentCompleted");
    var payload = (com.fasterxml.jackson.databind.node.ObjectNode) event.get("payload");
    payload.put("amount", "999.00");
    payload.put("paymentReference", "WRONG");
    payload.put("completedAt", java.time.Instant.now().toString());
    assertThatThrownBy(() -> paymentResults.accept(event.toString()))
        .isInstanceOf(com.example.claims.common.ApiException.class);
    assertThat(
            db.queryForObject(
                "select status from claim where id=?", String.class, UUID.fromString(id)))
        .isEqualTo("APPROVED");
    assertThat(db.queryForObject("select count(*) from processed_event", Integer.class))
        .isEqualTo(0);
  }

  @Test
  void concurrentSubmissionsRespectCapacity() throws Exception {
    db.update("update officer_profile set capacity=1 where user_id=?", DemoData.id("th.motor"));
    db.update("update officer_profile set capacity=0 where user_id=?", DemoData.id("th.property"));
    var actor = new com.example.claims.identity.Actor(DemoData.id("th.claimant"), "CLAIMANT", null);
    Map<String, Object> body =
        json.readValue(
            submission("th-MOTOR"), new com.fasterxml.jackson.core.type.TypeReference<>() {});
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var start = new java.util.concurrent.CountDownLatch(1);
      var first =
          executor.submit(
              () -> {
                start.await();
                return claimService.create(actor, body, UUID.randomUUID().toString());
              });
      var second =
          executor.submit(
              () -> {
                start.await();
                return claimService.create(actor, body, UUID.randomUUID().toString());
              });
      start.countDown();
      first.get(15, java.util.concurrent.TimeUnit.SECONDS);
      second.get(15, java.util.concurrent.TimeUnit.SECONDS);
    }
    assertThat(
            db.queryForObject(
                "select count(*) from claim where assignee_id=?",
                Integer.class,
                DemoData.id("th.motor")))
        .isEqualTo(1);
    assertThat(
            db.queryForObject(
                "select count(*) from claim where assignee_id is null", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void openApiDescribesSubmissionFieldsAndSecurity() throws Exception {
    JsonNode api =
        json.readTree(
            mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(api.at("/components/schemas/CreateClaim/properties/policyId/format").asText())
        .isEqualTo("uuid");
    assertThat(api.at("/components/securitySchemes/sessionCookie/name").asText())
        .isEqualTo("JSESSIONID");
  }

  @Test
  void sweepDoesNotStarveEligibleClaimsBehindAnIneligibleBatch() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    db.update("update officer_profile set capacity=0");
    db.update("update claim set assignee_id=null where id=?", UUID.fromString(id));
    db.update(
        """
      insert into claim(id,reference,policy_id,claimant_id,team_id,market_code,claim_type,currency,status,incident_at,location,description,policy_snapshot,created_at)
      select gen_random_uuid(), 'QUEUED-'||n, policy_id,claimant_id,team_id,market_code,claim_type,currency,status,incident_at,location,description,policy_snapshot,created_at-interval '1 day'
      from claim cross join generate_series(1,100) n where id=?
      """,
        UUID.fromString(id));
    String property = create(UUID.randomUUID().toString(), "th-PROPERTY").get("id").asText();
    db.update("update officer_profile set capacity=1 where user_id=?", DemoData.id("th.property"));
    db.update(
        "update officer_capability set readiness='IN_TRAINING' where officer_id=? and claim_type='MOTOR'",
        DemoData.id("th.property"));
    try {
      assignmentService.sweep();
      assertThat(
              db.queryForObject(
                  "select assignee_id from claim where id=?",
                  UUID.class,
                  UUID.fromString(property)))
          .isEqualTo(DemoData.id("th.property"));
    } finally {
      db.update(
          "update officer_capability set readiness='QUALIFIED' where officer_id=? and claim_type='MOTOR'",
          DemoData.id("th.property"));
    }
  }

  @Test
  void automaticAssignmentInvalidatesAStaleManagerVersion() throws Exception {
    db.update("update officer_profile set capacity=0");
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    db.update("update officer_profile set capacity=5");
    assignmentService.sweep();
    mvc.perform(
            post("/api/v1/claims/" + id + "/reassign")
                .with(user("th.manager"))
                .with(csrf())
                .header("If-Match", "\"0\"")
                .contentType("application/json")
                .content(
                    json.writeValueAsString(
                        Map.of("officerId", DemoData.id("th.property"), "reason", "Old view"))))
        .andExpect(status().isPreconditionFailed());
  }

  @Test
  void paymentFailuresAreInternalAndStaffCanSeeTheReason() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    command(id, "start-review", "th.motor", 0, "{}");
    command(
        id, "approve", "th.motor", 1, "{\"approvedAmount\":\"100\",\"explanation\":\"Approved\"}");
    db.update("update payment_request set status='FAILED',last_error='BANK_UNAVAILABLE'");
    mvc.perform(get("/api/v1/claims/" + id).with(user("th.claimant")))
        .andExpect(jsonPath("$.payment.status").value("PENDING"))
        .andExpect(jsonPath("$.payment.lastError").doesNotExist());
    mvc.perform(get("/api/v1/claims/" + id).with(user("th.motor")))
        .andExpect(jsonPath("$.payment.lastError").value("BANK_UNAVAILABLE"));
  }

  @Test
  void evidenceReusePreservesTheEarlierRequestAssociation() throws Exception {
    String id = create(UUID.randomUUID().toString(), "th-MOTOR").get("id").asText();
    command(id, "start-review", "th.motor", 0, "{}");
    var waiting =
        command(id, "information-requests", "th.motor", 1, "{\"question\":\"Evidence?\"}");
    String first = waiting.get("openInformationRequest").get("id").asText();
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "report.pdf", "application/pdf", "%PDF-1.4 evidence".getBytes());
    String attachment =
        json.readTree(
                mvc.perform(
                        multipart("/api/v1/claims/" + id + "/attachments")
                            .file(file)
                            .param(
                                "requirementId",
                                db.queryForObject(
                                        "select id from document_requirement where claim_id=? and code='OTHER'",
                                        UUID.class,
                                        UUID.fromString(id))
                                    .toString())
                            .header(
                                "If-Match",
                                "\""
                                    + db.queryForObject(
                                        "select version from claim where id=?",
                                        Long.class,
                                        UUID.fromString(id))
                                    + "\"")
                            .header("Idempotency-Key", UUID.randomUUID())
                            .with(user("th.claimant"))
                            .with(csrf()))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .get("id")
            .asText();
    String response =
        json.writeValueAsString(
            Map.of("response", "See report", "attachmentIds", List.of(attachment)));
    command(id, "information-requests/" + first + "/response", "th.claimant", 3, response);
    var again =
        command(
            id,
            "information-requests",
            "th.motor",
            4,
            "{\"question\":\"Confirm the same report?\"}");
    String second = again.get("openInformationRequest").get("id").asText();
    command(id, "information-requests/" + second + "/response", "th.claimant", 5, response);
    assertThat(
            db.queryForObject(
                "select request_id from attachment where id=?",
                UUID.class,
                UUID.fromString(attachment)))
        .isEqualTo(UUID.fromString(first));
    assertThat(
            db.queryForObject(
                "select count(*) from information_request_attachment where attachment_id=?",
                Integer.class,
                UUID.fromString(attachment)))
        .isEqualTo(2);
  }

  @Test
  void openApiDescribesRoleSpecificClaimSuccessResponses() throws Exception {
    JsonNode api =
        json.readTree(
            mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString());
    assertThat(api.at("/components/schemas/ClaimantClaim/properties/version/type").asText())
        .isEqualTo("integer");
    assertThat(
            api.at("/components/schemas/ClaimantClaim/properties/estimatedAmount").isMissingNode())
        .isTrue();
    assertThat(api.at("/components/schemas/StaffClaim/properties/estimatedAmount/type").asText())
        .isEqualTo("string");
    assertThat(
            api.at(
                    "/paths/~1api~1v1~1claims~1{id}/get/responses/200/content/application~1json/schema/anyOf")
                .size())
        .isEqualTo(2);
    assertThat(api.at("/components/schemas/ClaimPage/properties/items/items/$ref").asText())
        .endsWith("ClaimSummary");
  }

  private String submission(String policy) throws Exception {
    return json.writeValueAsString(
        Map.of(
            "policyId",
            DemoData.id(policy),
            "incidentType",
            "OTHER",
            "checklistVersion",
            "demo-1",
            "documentDeclarations",
            List.of(Map.of("code", "INCIDENT_EVIDENCE", "intent", "UPLOAD_LATER")),
            "incidentAt",
            "2026-11-30T08:30:00Z",
            "location",
            "Bangkok",
            "description",
            "Parked vehicle damaged."));
  }

  private JsonNode create(String key, String policy) throws Exception {
    return json.readTree(
        mvc.perform(
                post("/api/v1/claims")
                    .with(user("th.claimant"))
                    .with(csrf())
                    .header("Idempotency-Key", key)
                    .contentType("application/json")
                    .content(submission(policy)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private JsonNode command(String id, String action, String login, long version, String body)
      throws Exception {
    if (action.equals("approve")) {
      var item =
          db.queryForObject(
              "select id from document_requirement where claim_id=? and required",
              UUID.class,
              UUID.fromString(id));
      mvc.perform(
              post("/api/v1/claims/" + id + "/document-checklist/" + item + "/waiver")
                  .with(user(login))
                  .with(csrf())
                  .header("If-Match", "\"" + version + "\"")
                  .header("Idempotency-Key", UUID.randomUUID())
                  .contentType("application/json")
                  .content("{\"waived\":true,\"reason\":\"Fixture evidence already assessed.\"}"))
          .andExpect(status().isOk());
      version++;
    }
    return json.readTree(
        mvc.perform(
                post("/api/v1/claims/" + id + "/" + action)
                    .with(user(login))
                    .with(csrf())
                    .header("If-Match", "\"" + version + "\"")
                    .header("Idempotency-Key", UUID.randomUUID())
                    .contentType("application/json")
                    .content(body))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }
}
