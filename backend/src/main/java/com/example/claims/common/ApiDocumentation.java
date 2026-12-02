package com.example.claims.common;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.*;
import io.swagger.v3.oas.models.responses.*;
import io.swagger.v3.oas.models.security.*;
import java.util.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;

@Configuration
public class ApiDocumentation {
  @Bean
  OpenApiCustomizer claimsContract() {
    return api -> {
      api.setInfo(
          new Info()
              .title("Claims Management API")
              .version("1.0")
              .description(
                  "Local claims prototype. Session login and CSRF are required. All resources enforce ownership and market scope. See docs/api.md for the walkthrough and docs/events.md for Kafka contracts."));
      var components = api.getComponents();
      if (components == null) {
        components = new Components();
        api.setComponents(components);
      }
      components.addSecuritySchemes(
          "sessionCookie",
          new SecurityScheme()
              .type(SecurityScheme.Type.APIKEY)
              .in(SecurityScheme.In.COOKIE)
              .name("JSESSIONID"));
      components.addSchemas(
          "CreateClaim",
          object(
              Map.of(
                  "policyId",
                  new StringSchema().format("uuid"),
                  "incidentAt",
                  new StringSchema().format("date-time"),
                  "location",
                  text(300),
                  "description",
                  text(5000),
                  "incidentType",
                  text(32),
                  "checklistVersion",
                  text(80),
                  "documentDeclarations",
                  new ArraySchema()
                      .items(
                          object(
                              Map.of(
                                  "code",
                                  text(80),
                                  "intent",
                                  new StringSchema()._enum(List.of("UPLOAD_NOW", "UPLOAD_LATER"))),
                              List.of("code", "intent")))),
              List.of(
                  "policyId",
                  "incidentAt",
                  "location",
                  "description",
                  "incidentType",
                  "checklistVersion",
                  "documentDeclarations")));
      components.addSchemas(
          "ApproveClaim",
          object(
              Map.of("approvedAmount", money(), "explanation", text(5000)),
              List.of("approvedAmount", "explanation")));
      components.addSchemas("RejectClaim", object(Map.of("reason", text(5000)), List.of("reason")));
      components.addSchemas(
          "InformationRequest", object(Map.of("question", text(5000)), List.of("question")));
      components.addSchemas(
          "InformationResponse",
          object(
              Map.of(
                  "response",
                  new StringSchema().maxLength(5000),
                  "attachmentIds",
                  new ArraySchema().items(new StringSchema().format("uuid")).maxItems(10)),
              List.of()));
      components.addSchemas(
          "Estimate",
          object(
              Map.of("amount", money().nullable(true), "rationale", text(5000)),
              List.of("rationale")));
      components.addSchemas("Message", object(Map.of("body", text(5000)), List.of("body")));
      components.addSchemas(
          "Reassign",
          object(
              Map.of("officerId", new StringSchema().format("uuid"), "reason", text(5000)),
              List.of("officerId", "reason")));
      components.addSchemas(
          "Capacity",
          object(
              Map.of(
                  "capacity",
                  new IntegerSchema()
                      .minimum(java.math.BigDecimal.ZERO)
                      .maximum(new java.math.BigDecimal("100")),
                  "reason",
                  text(5000)),
              List.of("capacity", "reason")));
      components.addSchemas(
          "Capability",
          object(
              Map.of(
                  "readiness",
                  new StringSchema()._enum(List.of("QUALIFIED", "IN_TRAINING")),
                  "reason",
                  text(5000)),
              List.of("readiness", "reason")));
      components.addSchemas(
          "Problem",
          object(
              Map.of(
                  "type",
                  new StringSchema(),
                  "title",
                  new StringSchema(),
                  "status",
                  new IntegerSchema(),
                  "detail",
                  new StringSchema(),
                  "code",
                  new StringSchema(),
                  "traceId",
                  new StringSchema(),
                  "fieldErrors",
                  new ArraySchema().items(new ObjectSchema())),
              List.of("status", "code", "detail")));
      ResponseSchemas.register(components);
      api.getPaths()
          .forEach(
              (path, item) ->
                  item.readOperationsMap()
                      .forEach(
                          (method, operation) -> {
                            operation.setSecurity(
                                path.endsWith("/csrf")
                                    ? List.of()
                                    : List.of(new SecurityRequirement().addList("sessionCookie")));
                            operation.setDescription(
                                "Backend verifies role, ownership and market scope. "
                                    + (path.contains("teams/me")
                                        ? "Restricted to the current staff team. "
                                        : "")
                                    + "See the API guide for state preconditions and role-specific response fields.");
                            String schema = null;
                            if (method == PathItem.HttpMethod.POST && path.equals("/api/v1/claims"))
                              schema = "CreateClaim";
                            else if (path.endsWith("/approve")) schema = "ApproveClaim";
                            else if (path.endsWith("/reject")) schema = "RejectClaim";
                            else if (path.endsWith("/information-requests"))
                              schema = "InformationRequest";
                            else if (path.endsWith("/response")) schema = "InformationResponse";
                            else if (path.endsWith("/estimate")) schema = "Estimate";
                            else if (path.endsWith("/reassign")) schema = "Reassign";
                            else if (path.endsWith("/capacity")) schema = "Capacity";
                            else if (path.contains("/capabilities/")) schema = "Capability";
                            else if (method == PathItem.HttpMethod.POST
                                && (path.endsWith("/messages") || path.endsWith("/internal-notes")))
                              schema = "Message";
                            if (schema != null)
                              operation.setRequestBody(
                                  new RequestBody()
                                      .required(true)
                                      .content(
                                          new Content()
                                              .addMediaType(
                                                  "application/json",
                                                  new MediaType()
                                                      .schema(
                                                          new Schema<>()
                                                              .$ref(
                                                                  "#/components/schemas/"
                                                                      + schema)))));
                            if (Set.of(
                                    PathItem.HttpMethod.POST,
                                    PathItem.HttpMethod.PUT,
                                    PathItem.HttpMethod.PATCH)
                                .contains(method))
                              operation.addParametersItem(
                                  new Parameter()
                                      .name("X-XSRF-TOKEN")
                                      .in("header")
                                      .required(true)
                                      .description("Token from GET /api/v1/auth/csrf after login")
                                      .schema(new StringSchema()));
                            if (operation.getParameters() != null)
                              operation
                                  .getParameters()
                                  .forEach(
                                      p -> {
                                        if (Set.of("If-Match", "Idempotency-Key")
                                            .contains(p.getName())) p.setRequired(true);
                                      });
                            if (operation.getResponses() == null)
                              operation.setResponses(new ApiResponses());
                            ResponseSchemas.apply(path, method, operation);
                            for (String code :
                                List.of("401", "403", "404", "409", "412", "422", "428"))
                              operation
                                  .getResponses()
                                  .addApiResponse(
                                      code,
                                      new ApiResponse()
                                          .description(
                                              "See Problem.code and detail; input validation or access/workflow precondition failed.")
                                          .content(
                                              new Content()
                                                  .addMediaType(
                                                      "application/problem+json",
                                                      new MediaType()
                                                          .schema(
                                                              new Schema<>()
                                                                  .$ref(
                                                                      "#/components/schemas/Problem")))));
                          }));
      var loginSchema =
          object(
              Map.of(
                  "username",
                  new StringSchema().example("th.claimant"),
                  "password",
                  new StringSchema().format("password")),
              List.of("username", "password"));
      api.getPaths()
          .addPathItem(
              "/api/v1/auth/login",
              new PathItem()
                  .post(
                      new Operation()
                          .operationId("login")
                          .summary("Sign in with a seeded local account")
                          .description(
                              "Get a CSRF token first, retain cookies, submit form data, then fetch a fresh token after login.")
                          .addParametersItem(
                              new Parameter()
                                  .name("X-XSRF-TOKEN")
                                  .in("header")
                                  .required(true)
                                  .schema(new StringSchema()))
                          .requestBody(
                              new RequestBody()
                                  .required(true)
                                  .content(
                                      new Content()
                                          .addMediaType(
                                              "application/x-www-form-urlencoded",
                                              new MediaType().schema(loginSchema))))
                          .responses(
                              new ApiResponses()
                                  .addApiResponse(
                                      "200", new ApiResponse().description("Session established"))
                                  .addApiResponse(
                                      "401",
                                      new ApiResponse().description("Invalid credentials")))));
    };
  }

  private static Schema text(int max) {
    return new StringSchema().minLength(1).maxLength(max);
  }

  private static Schema money() {
    return new StringSchema()
        .pattern("^[0-9]+(\\.[0-9]{1,2})?$")
        .example("38000.00")
        .description("Positive decimal string using the policy currency precision.");
  }

  private static ObjectSchema object(Map<String, Schema> properties, List<String> required) {
    var schema = new ObjectSchema();
    schema.setProperties(new LinkedHashMap<>(properties));
    schema.setRequired(required);
    return schema;
  }
}
