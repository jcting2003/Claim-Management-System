package com.example.claims;

import static org.assertj.core.api.Assertions.*;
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
class DocumentChecklistIntegrationTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;

  @Test
  void previewAndDeferredSubmission() throws Exception {
    var policy = DemoData.id("th-MOTOR");
    var preview =
        json.readTree(
            mvc.perform(
                    get("/api/v1/policies/" + policy + "/document-checklist")
                        .param("incidentType", "COLLISION")
                        .with(user("th.claimant")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    var declarations = new ArrayList<Map<String, String>>();
    for (var item : preview.get("items"))
      if (item.get("required").asBoolean())
        declarations.add(Map.of("code", item.get("code").asText(), "intent", "UPLOAD_LATER"));
    assertThat(declarations).hasSize(2);
    var body =
        new HashMap<String, Object>(
            Map.of(
                "policyId",
                policy,
                "incidentAt",
                "2026-11-30T08:30:00Z",
                "location",
                "Bangkok",
                "description",
                "Parked vehicle damaged."));
    mvc.perform(
            post("/api/v1/claims")
                .with(user("th.claimant"))
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json")
                .content(json.writeValueAsBytes(body)))
        .andExpect(status().isUnprocessableEntity());
    body.put("incidentType", "COLLISION");
    body.put("checklistVersion", preview.get("version").asText());
    body.put("documentDeclarations", declarations);
    var claim =
        json.readTree(
            mvc.perform(
                    post("/api/v1/claims")
                        .with(user("th.claimant"))
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(body)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString());
    mvc.perform(
            get("/api/v1/claims/" + claim.get("id").asText() + "/document-checklist")
                .with(user("th.claimant")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.approvalBlocked").value(true))
        .andExpect(jsonPath("$.items[0].status").value("DEFERRED"));
  }

  @Autowired JdbcTemplate db;

  @BeforeEach
  void reset() {
    db.execute(
        "truncate attachment,message,information_request,audit_event,processed_event,outbox_event,payment_request,idempotency_record,claim cascade");
    db.update("update officer_profile set capacity=5,last_assigned_at=null");
  }

  private JsonNode create() throws Exception {
    var body =
        Map.of(
            "policyId",
            DemoData.id("th-MOTOR"),
            "incidentType",
            "OTHER",
            "checklistVersion",
            "demo-1",
            "documentDeclarations",
            List.of(Map.of("code", "INCIDENT_EVIDENCE", "intent", "UPLOAD_NOW")),
            "incidentAt",
            "2026-11-30T08:30:00Z",
            "location",
            "Bangkok",
            "description",
            "Vehicle damage");
    return result(
        mvc.perform(
            post("/api/v1/claims")
                .with(user("th.claimant"))
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json")
                .content(json.writeValueAsBytes(body))),
        201);
  }

  private JsonNode result(ResultActions action, int status) throws Exception {
    var raw = action.andExpect(status().is(status)).andReturn().getResponse().getContentAsString();
    return raw.isEmpty() ? json.nullNode() : json.readTree(raw);
  }

  private String base(JsonNode claim) {
    return "/api/v1/claims/" + claim.get("id").asText();
  }

  private JsonNode checklist(String path) throws Exception {
    return result(mvc.perform(get(path + "/document-checklist").with(user("th.claimant"))), 200);
  }

  private ResultActions command(String path, String actor, long version, Object body)
      throws Exception {
    return mvc.perform(
        post(path)
            .with(user(actor))
            .with(csrf())
            .header("If-Match", "\"" + version + "\"")
            .header("Idempotency-Key", UUID.randomUUID())
            .contentType("application/json")
            .content(json.writeValueAsBytes(body)));
  }

  private ResultActions upload(
      String path, String item, String replacement, long version, String key, String content)
      throws Exception {
    var req =
        multipart(path + "/attachments")
            .file("file", content.getBytes())
            .param("requirementId", item)
            .with(user("th.claimant"))
            .with(csrf())
            .header("If-Match", "\"" + version + "\"")
            .header("Idempotency-Key", key);
    if (replacement != null) req.param("replacesAttachmentId", replacement);
    return mvc.perform(req);
  }

  @Test
  void reviewReplacementReplayGateAndPrivateAlerts() throws Exception {
    var path = base(create());
    var items = checklist(path).get("items");
    String item = items.get(0).get("id").asText(), other = items.get(1).get("id").asText();
    result(command(path + "/start-review", "th.motor", 0, Map.of()), 200);
    var decision = Map.of("approvedAmount", "100", "explanation", "Verified.");
    result(command(path + "/approve", "th.motor", 1, decision), 409);
    var key = UUID.randomUUID().toString();
    var file = result(upload(path, item, null, 1, key, "%PDF-first"), 201);
    assertThat(result(upload(path, item, null, 1, key, "%PDF-first"), 201).get("id"))
        .isEqualTo(file.get("id"));
    result(upload(path, item, null, 1, key, "%PDF-changed"), 409);
    assertThat(file.get("claimVersion").asInt()).isEqualTo(2);
    String id = file.get("id").asText(), review = path + "/attachments/" + id + "/review";
    result(command(review, "th.manager", 2, Map.of("decision", "ACCEPT")), 403);
    result(command(review, "th.property", 2, Map.of("decision", "ACCEPT")), 404);
    result(command(review, "th.motor", 2, Map.of("decision", "REJECT")), 422);
    result(
        command(
            review, "th.motor", 2, Map.of("decision", "REJECT", "reason", "Need clearer evidence")),
        200);
    var alerts =
        result(mvc.perform(get("/api/v1/notifications").with(user("th.claimant"))), 200)
            .get("items");
    assertThat(alerts.size()).isEqualTo(1);
    assertThat(alerts.get(0).get("requirementId").asText()).isEqualTo(item);
    assertThat(
            result(mvc.perform(get("/api/v1/notifications").with(user("hk.manager"))), 200)
                .get("items")
                .size())
        .isZero();
    result(upload(path, other, id, 3, "cross", "%PDF-replacement"), 404);
    var next = result(upload(path, item, id, 3, "replace", "%PDF-replacement"), 201);
    result(
        command(review, "th.motor", 4, Map.of("decision", "ACCEPT", "reason", "Corrected")), 409);
    var nextReview = path + "/attachments/" + next.get("id").asText() + "/review";
    result(command(nextReview, "th.motor", 3, Map.of("decision", "ACCEPT")), 412);
    var accepted = result(command(nextReview, "th.motor", 4, Map.of("decision", "ACCEPT")), 200);
    assertThat(accepted.get("approvalBlocked").asBoolean()).isFalse();
    assertThat(accepted.at("/items/0/files").size()).isEqualTo(2);
    assertThat(accepted.at("/items/0/reviews").size()).isEqualTo(2);
    result(command(path + "/approve", "th.motor", 5, decision), 200);
    result(upload(path, item, null, 6, "terminal", "%PDF-test"), 409);
  }

  @Test
  void limitsCorrectionsAndScopedReview() throws Exception {
    var claim = create();
    var path = base(claim);
    String item = checklist(path).at("/items/0/id").asText();
    result(upload(path, item, null, 0, "invalid", "invalid signature"), 415);
    var file = result(upload(path, item, null, 0, "first", "%PDF-first"), 201);
    String review = path + "/attachments/" + file.get("id").asText() + "/review";
    result(
        command(review, "th.motor", 1, Map.of("decision", "REJECT", "reason", "Unreadable")), 200);
    result(command(review, "th.motor", 2, Map.of("decision", "ACCEPT")), 422);
    result(
        command(
            review, "th.motor", 2, Map.of("decision", "ACCEPT", "reason", "Corrected assessment")),
        200);
    result(command(review, "th.motor", 2, Map.of("decision", "REJECT", "reason", "Stale")), 412);
    for (int i = 0; i < 9; i++)
      result(upload(path, item, null, 3 + i, "extra" + i, "%PDF-extra"), 201);
    result(upload(path, item, null, 12, "full", "%PDF-extra"), 409);
    var cid = UUID.fromString(claim.get("id").asText());
    db.update(
        "insert into attachment(id,claim_id,requirement_id,uploader_id,storage_key,original_name,media_type,bytes,current) select gen_random_uuid(),?,?,?,gen_random_uuid()::text,'archived.pdf','application/pdf',10,false from generate_series(1,90)",
        cid,
        UUID.fromString(item),
        DemoData.id("th.claimant"));
    result(
        upload(path, checklist(path).at("/items/1/id").asText(), null, 12, "max", "%PDF-extra"),
        409);
    result(
        command(
            path + "/reassign",
            "th.manager",
            12,
            Map.of("officerId", DemoData.id("th.property"), "reason", "Coverage")),
        200);
    result(
        command(review, "th.motor", 13, Map.of("decision", "REJECT", "reason", "Incorrect")), 404);
    assertThat(
            result(mvc.perform(get("/api/v1/notifications").with(user("th.motor"))), 200)
                .get("items")
                .size())
        .isZero();
    db.update(
        "update officer_capability set readiness='IN_TRAINING' where officer_id=? and claim_type='MOTOR'",
        DemoData.id("th.property"));
    try {
      result(
          command(review, "th.property", 13, Map.of("decision", "REJECT", "reason", "Incorrect")),
          403);
    } finally {
      db.update(
          "update officer_capability set readiness='QUALIFIED' where officer_id=? and claim_type='MOTOR'",
          DemoData.id("th.property"));
    }
  }

  @Test
  void approvalAndWaiverClearSerialize() throws Exception {
    String path = base(create()),
        item = checklist(path).at("/items/0/id").asText(),
        waiver = path + "/document-checklist/" + item + "/waiver";
    result(command(path + "/start-review", "th.motor", 0, Map.of()), 200);
    result(
        command(
            waiver,
            "th.motor",
            1,
            Map.of("waived", true, "reason", "Evidence verified separately")),
        200);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var start = new java.util.concurrent.CountDownLatch(1);
      var approval =
          pool.submit(
              () -> {
                start.await();
                return command(
                        path + "/approve",
                        "th.motor",
                        2,
                        Map.of("approvedAmount", "100", "explanation", "Approved"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
              });
      var clear =
          pool.submit(
              () -> {
                start.await();
                return command(
                        waiver,
                        "th.motor",
                        2,
                        Map.of("waived", false, "reason", "Further assessment"))
                    .andReturn()
                    .getResponse()
                    .getStatus();
              });
      start.countDown();
      assertThat(
              List.of(
                  approval.get(15, java.util.concurrent.TimeUnit.SECONDS),
                  clear.get(15, java.util.concurrent.TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(200, 412);
      var checklist = checklist(path);
      assertThat(checklist.get("version").asInt()).isEqualTo(3);
      assertThat(checklist.get("approvalBlocked").asBoolean()).isEqualTo(approval.get() == 412);
    }
  }

  @Test
  void migrationPreservesExistingEvidenceAsOptionalOther() throws Exception {
    String schema = "legacy_test_" + UUID.randomUUID().toString().replace("-", "");
    var source = db.getDataSource();
    var v5 =
        org.flywaydb.core.Flyway.configure()
            .dataSource(source)
            .schemas(schema)
            .defaultSchema(schema)
            .target("5")
            .load();
    try {
      v5.migrate();
      for (String table : List.of("market", "team"))
        db.execute("insert into " + schema + "." + table + " select * from tests." + table);
      db.execute(
          "insert into "
              + schema
              + ".app_user select id,account_code,'obsolete',display_name,role,team_id,active from tests.app_user");
      db.execute("insert into " + schema + ".policy select * from tests.policy");
      var c = create();
      String id = c.get("id").asText();
      UUID cid = UUID.fromString(id), fid = UUID.randomUUID();
      String fields =
          "id,reference,policy_id,claimant_id,team_id,market_code,claim_type,currency,status,incident_at,location,description,policy_snapshot";
      db.update(
          "insert into "
              + schema
              + ".claim("
              + fields
              + ") select "
              + fields
              + " from tests.claim where id=?",
          cid);
      db.update(
          "insert into "
              + schema
              + ".attachment(id,claim_id,uploader_id,storage_key,original_name,media_type,bytes) values(?,?,?,'legacy','old.pdf','application/pdf',10)",
          fid,
          cid,
          DemoData.id("th.claimant"));
      org.flywaydb.core.Flyway.configure()
          .dataSource(source)
          .schemas(schema)
          .defaultSchema(schema)
          .load()
          .migrate();
      assertThat(
              db.queryForObject(
                  "select legacy_checklist from " + schema + ".claim where id=?",
                  Boolean.class,
                  cid))
          .isTrue();
      assertThat(
              db.queryForObject(
                  "select r.code from "
                      + schema
                      + ".document_requirement r join "
                      + schema
                      + ".attachment a on a.requirement_id=r.id where a.id=? and not r.required",
                  String.class,
                  fid))
          .isEqualTo("OTHER");
    } finally {
      db.execute("drop schema " + schema + " cascade");
    }
  }

  @Test
  void invalidDeclarationsAndPrivatePreview() throws Exception {
    String policy = DemoData.id("th-MOTOR").toString();
    result(
        mvc.perform(
            get("/api/v1/policies/" + policy + "/document-checklist")
                .param("incidentType", "THEFT")
                .with(user("th.other"))),
        404);
    var body =
        new HashMap<String, Object>(
            Map.of(
                "policyId",
                policy,
                "incidentAt",
                "2026-11-30T08:30:00Z",
                "location",
                "Bangkok",
                "description",
                "Missing vehicle",
                "incidentType",
                "THEFT",
                "checklistVersion",
                "demo-1",
                "documentDeclarations",
                List.of()));
    for (var invalid : List.of("incomplete", "version", "legacy")) {
      if (invalid.equals("version")) body.put("checklistVersion", "outdated");
      if (invalid.equals("legacy")) body.put("legacyChecklist", true);
      result(
          mvc.perform(
              post("/api/v1/claims")
                  .with(user("th.claimant"))
                  .with(csrf())
                  .header("Idempotency-Key", UUID.randomUUID())
                  .contentType("application/json")
                  .content(json.writeValueAsBytes(body))),
          invalid.equals("version") ? 409 : 422);
    }
    assertThat(db.queryForObject("select count(*) from claim", Integer.class)).isZero();
  }

  @Test
  void deferralIsOwnerOnlyAndCannotHideEvidence() throws Exception {
    String path = base(create()),
        item = checklist(path).at("/items/0/id").asText(),
        url = path + "/document-checklist/" + item + "/deferral";
    for (String actor : List.of("th.motor", "th.other", "th.claimant")) {
      var response =
          mvc.perform(
              put(url)
                  .with(user(actor))
                  .with(csrf())
                  .header("If-Match", "\"0\"")
                  .contentType("application/json")
                  .content("{\"deferred\":true,\"reason\":\"Waiting for repairer\"}"));
      result(response, actor.equals("th.motor") ? 403 : actor.equals("th.other") ? 404 : 200);
    }
    assertThat(checklist(path).at("/items/0/deferReason").asText())
        .isEqualTo("Waiting for repairer");
    result(upload(path, item, null, 1, "arrived", "%PDF-report"), 201);
    result(
        mvc.perform(
            put(url)
                .with(user("th.claimant"))
                .with(csrf())
                .header("If-Match", "\"2\"")
                .contentType("application/json")
                .content("{\"deferred\":true}")),
        422);
    assertThat(checklist(path).at("/items/0/deferred").asBoolean()).isFalse();
  }

  @Test
  void uploadStreamsContentAndReplaysWithoutWritingAnotherFile() throws Exception {
    var path = base(create());
    var item = checklist(path).at("/items/0/id").asText();
    byte[] content =
        "%PDF-demo streaming evidence".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "stream.pdf", "application/pdf", content) {
          @Override
          public byte[] getBytes() {
            throw new AssertionError("Multipart content must be streamed.");
          }
        };
    var key = UUID.randomUUID().toString();
    String id = null;
    for (int i = 0; i < 2; i++) {
      var response =
          result(
              mvc.perform(
                  multipart(path + "/attachments")
                      .file(file)
                      .param("requirementId", item)
                      .with(user("th.claimant"))
                      .with(csrf())
                      .header("If-Match", "\"0\"")
                      .header("Idempotency-Key", key)),
              201);
      if (i == 0) id = response.get("id").asText();
      else assertThat(response.get("id").asText()).isEqualTo(id);
    }
    var stored =
        mvc.perform(get(path + "/attachments/" + id + "/content").with(user("th.claimant")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(stored).containsExactly(content);
    assertThat(checklist(path).at("/items/0/files").size()).isOne();
    assertThat(checklist(path).get("events").size()).isOne();
  }

  @Autowired com.example.claims.attachments.DocumentTemplates templates;

  @Test
  void catalogUpgradePreservesSubmittedClaimSnapshot() throws Exception {
    String path = base(create());
    String previewUrl = "/api/v1/policies/" + DemoData.id("th-MOTOR") + "/document-checklist";
    var originalPreview =
        result(
            mvc.perform(get(previewUrl).param("incidentType", "OTHER").with(user("th.claimant"))),
            200);
    var saved = checklist(path).get("items");
    assertThat(saved.size()).isEqualTo(originalPreview.get("items").size());
    for (int i = 0; i < saved.size(); i++) {
      for (String field : List.of("code", "title", "guidance", "required"))
        assertThat(saved.get(i).get(field))
            .isEqualTo(originalPreview.at("/items/" + i + "/" + field));
    }
    var field = com.example.claims.attachments.DocumentTemplates.class.getDeclaredField("catalog");
    field.setAccessible(true);
    var originalCatalog = field.get(templates);
    var next = json.valueToTree(originalCatalog);
    ((com.fasterxml.jackson.databind.node.ObjectNode) next).put("version", "demo-2");
    var updated =
        (com.fasterxml.jackson.databind.node.ObjectNode) next.at("/items/INCIDENT_EVIDENCE");
    updated.put("title", "Revised incident details");
    updated.put("guidance", "Include a witness account.");
    var templatesByCategory =
        (com.fasterxml.jackson.databind.node.ObjectNode) next.get("templates");
    templatesByCategory.putArray("*/MOTOR/OTHER").add("DAMAGE_PHOTOS").add("INCIDENT_EVIDENCE");
    try {
      field.set(templates, json.treeToValue(next, originalCatalog.getClass()));
      var preview =
          result(
              mvc.perform(get(previewUrl).param("incidentType", "OTHER").with(user("th.claimant"))),
              200);
      assertThat(preview.get("version").asText()).isEqualTo("demo-2");
      assertThat(preview.at("/items/0/code").asText()).isEqualTo("DAMAGE_PHOTOS");
      assertThat(preview.at("/items/1/title").asText()).isEqualTo("Revised incident details");
      assertThat(preview.at("/items/1/guidance").asText()).isEqualTo("Include a witness account.");
      assertThat(preview.at("/items/0/required").asBoolean()).isTrue();
      assertThat(checklist(path).get("items")).isEqualTo(saved);
    } finally {
      field.set(templates, originalCatalog);
    }
  }
}
