package com.example.claims;

import com.example.claims.identity.DemoData;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"claims.payments-enabled=false","spring.flyway.default-schema=tests","spring.datasource.hikari.connection-init-sql=SET search_path TO tests"})
@AutoConfigureMockMvc @ActiveProfiles("local")
class BackendIntegrationTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JdbcTemplate db;
    @Autowired com.example.claims.payments.PaymentResults paymentResults;
    @BeforeEach void reset(){db.execute("truncate attachment,message,information_request,audit_event,processed_event,outbox_event,payment_request,idempotency_record,claim cascade");db.update("update officer_profile set capacity=5,last_assigned_at=null");}
    @Test void sessionCsrfAndPolicyOwnership()throws Exception{
        mvc.perform(get("/api/v1/policies")).andExpect(status().isUnauthorized());
        mvc.perform(formLogin("/api/v1/auth/login").user("th.claimant").password("DemoPass123!")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/policies").with(user("th.claimant"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/v1/policies/"+DemoData.id("hk-MOTOR")).with(user("th.claimant"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/claims").with(user("th.claimant")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
    }
    @Test void submissionRetriesAndForeignPolicyAreSafe()throws Exception{
        String key=UUID.randomUUID().toString();JsonNode first=create(key,"th-MOTOR");JsonNode repeated=create(key,"th-MOTOR");
        assertThat(first.get("id")).isEqualTo(repeated.get("id"));assertThat(db.queryForObject("select count(*) from claim",Integer.class)).isEqualTo(1);
        mvc.perform(post("/api/v1/claims").with(user("th.claimant")).with(csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(submission("hk-MOTOR"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/claims/"+first.get("id").asText()).with(user("th.other"))).andExpect(status().isNotFound());
    }
    @Test void lifecycleAndPrivateDataAndStaleWrites()throws Exception{
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        JsonNode reviewed=command(id,"start-review","th.motor",0,"{}");
        assertThat(reviewed.get("status").asText()).isEqualTo("UNDER_REVIEW");
        mvc.perform(post("/api/v1/claims/"+id+"/approve").with(user("th.motor")).with(csrf()).header("If-Match","\"0\"").header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"approvedAmount\":\"100\",\"explanation\":\"Valid\"}")).andExpect(status().isPreconditionFailed());
        JsonNode waiting=command(id,"information-requests","th.motor",1,"{\"question\":\"Please supply the repair report.\"}");
        assertThat(waiting.get("status").asText()).isEqualTo("INFORMATION_NEEDED");
        String request=waiting.get("openInformationRequest").get("id").asText();
        command(id,"information-requests/"+request+"/response","th.claimant",2,"{\"response\":\"The garage confirms the damage.\",\"attachmentIds\":[]}");
        JsonNode approved=command(id,"approve","th.motor",3,"{\"approvedAmount\":\"38000.00\",\"explanation\":\"Covered repair costs.\"}");
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(db.queryForObject("select count(*) from outbox_event",Integer.class)).isEqualTo(1);
        String claimant=mvc.perform(get("/api/v1/claims/"+id).with(user("th.claimant"))).andReturn().getResponse().getContentAsString();
        assertThat(claimant).doesNotContain("estimatedAmount","assigneeId","lastError");
    }
    @Test void assignmentUsesQualifiedOverflowAndNeverTrainees()throws Exception{
        db.update("update officer_profile set capacity=0 where user_id=?",DemoData.id("th.motor"));
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        assertThat(db.queryForObject("select assignee_id from claim where id=?",UUID.class,UUID.fromString(id))).isEqualTo(DemoData.id("th.property"));
    }
    @Test void managersCanReassignButCannotRemoveAnActiveCapability()throws Exception{
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        mvc.perform(put("/api/v1/teams/me/officers/"+DemoData.id("th.motor")+"/capabilities/MOTOR").with(user("th.manager")).with(csrf()).contentType("application/json").content("{\"readiness\":\"IN_TRAINING\",\"reason\":\"Retraining\"}")).andExpect(status().isConflict());
        command(id,"reassign","th.manager",0,json.writeValueAsString(Map.of("officerId",DemoData.id("th.property"),"reason","Workload adjustment")));
        assertThat(db.queryForObject("select assignee_id from claim where id=?",UUID.class,UUID.fromString(id))).isEqualTo(DemoData.id("th.property"));
        mvc.perform(get("/api/v1/claims/"+id).with(user("hk.manager"))).andExpect(status().isNotFound());
    }
    @Test void messagesEvidenceAndReportingStayScoped()throws Exception{
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        mvc.perform(post("/api/v1/claims/"+id+"/internal-notes").with(user("th.motor")).with(csrf()).contentType("application/json").content("{\"body\":\"Internal assessment only\"}")).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/claims/"+id+"/internal-notes").with(user("th.claimant"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/claims/"+id+"/messages").with(user("th.claimant"))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        var file=new org.springframework.mock.web.MockMultipartFile("file","report.pdf","application/pdf","%PDF-1.4\n demo evidence".getBytes());
        JsonNode uploaded=json.readTree(mvc.perform(multipart("/api/v1/claims/"+id+"/attachments").file(file).with(user("th.claimant")).with(csrf())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        mvc.perform(get("/api/v1/claims/"+id+"/attachments/"+uploaded.get("id").asText()+"/content").with(user("th.other"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/teams/me/exposure").with(user("th.manager"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].unestimatedCount").value(1));
        mvc.perform(get("/api/v1/teams/me/performance").with(user("th.manager"))).andExpect(status().isOk()).andExpect(jsonPath("$.decidedCount").value(0));
    }
    @Test void duplicateAndOutOfOrderPaymentResultsDoNotCorruptSettlement()throws Exception{
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        command(id,"start-review","th.motor",0,"{}");command(id,"approve","th.motor",1,"{\"approvedAmount\":\"100.00\",\"explanation\":\"Approved\"}");
        var event=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(db.queryForObject("select payload::text from outbox_event",String.class));
        event.put("eventId",UUID.randomUUID().toString());event.put("eventType","PaymentCompleted");
        var payload=(com.fasterxml.jackson.databind.node.ObjectNode)event.get("payload");payload.put("paymentReference","DEMO-PAY-1");payload.put("completedAt",java.time.Instant.now().toString());
        paymentResults.accept(event.toString());paymentResults.accept(event.toString());
        event.put("eventId",UUID.randomUUID().toString());paymentResults.accept(event.toString());
        event.put("eventId",UUID.randomUUID().toString());event.put("eventType","PaymentFailed");payload.put("failureCode","LATE_FAILURE");paymentResults.accept(event.toString());
        assertThat(db.queryForObject("select status from claim where id=?",String.class,UUID.fromString(id))).isEqualTo("SETTLED");
        assertThat(db.queryForObject("select count(*) from audit_event where action='SETTLED'",Integer.class)).isEqualTo(1);
    }
    @Test void mismatchedPaymentCannotSettleClaim()throws Exception{
        String id=create(UUID.randomUUID().toString(),"th-MOTOR").get("id").asText();
        command(id,"start-review","th.motor",0,"{}");command(id,"approve","th.motor",1,"{\"approvedAmount\":\"100.00\",\"explanation\":\"Approved\"}");
        var event=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(db.queryForObject("select payload::text from outbox_event",String.class));
        event.put("eventId",UUID.randomUUID().toString());event.put("eventType","PaymentCompleted");
        var payload=(com.fasterxml.jackson.databind.node.ObjectNode)event.get("payload");payload.put("amount","999.00");payload.put("paymentReference","WRONG");payload.put("completedAt",java.time.Instant.now().toString());
        assertThatThrownBy(()->paymentResults.accept(event.toString())).isInstanceOf(com.example.claims.common.ApiException.class);
        assertThat(db.queryForObject("select status from claim where id=?",String.class,UUID.fromString(id))).isEqualTo("APPROVED");
        assertThat(db.queryForObject("select count(*) from processed_event",Integer.class)).isEqualTo(0);
    }
    private String submission(String policy)throws Exception{return json.writeValueAsString(Map.of("policyId",DemoData.id(policy),"incidentAt","2026-11-30T08:30:00Z","location","Bangkok","description","Parked vehicle damaged."));}
    private JsonNode create(String key,String policy)throws Exception{return json.readTree(mvc.perform(post("/api/v1/claims").with(user("th.claimant")).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(submission(policy))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());}
    private JsonNode command(String id,String action,String login,long version,String body)throws Exception{return json.readTree(mvc.perform(post("/api/v1/claims/"+id+"/"+action).with(user(login)).with(csrf()).header("If-Match","\""+version+"\"").header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());}
}
