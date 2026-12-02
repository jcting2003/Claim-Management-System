package com.example.claims.attachments;

import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class DocumentTemplates {
  public record Item(String code, String title, String guidance, boolean required) {}

  public record Preview(
      String version, String marketCode, String claimType, String incidentType, List<Item> items) {}

  record Catalog(
      String version,
      Map<String, Map<String, String>> items,
      Map<String, List<String>> templates) {}

  private final Data d;
  private final Catalog catalog;

  public DocumentTemplates(Data d) throws java.io.IOException {
    this.d = d;
    try (var in = new ClassPathResource("document-templates.json").getInputStream()) {
      catalog = d.json.readValue(in, Catalog.class);
    }
  }

  public Preview preview(Actor actor, UUID policy, String incident) {
    actor.require("CLAIMANT");
    return template(
        d.one("select * from policy where id=? and claimant_id=?", policy, actor.id()), incident);
  }

  private Preview template(Map<String, Object> policy, String incident) {
    String market = (String) policy.get("market_code"), type = (String) policy.get("claim_type");
    String key = "/" + type + "/" + incident;
    var codes = catalog.templates.getOrDefault(market + key, catalog.templates.get("*" + key));
    if (codes == null) throw ApiException.invalid("Select an incident category for this policy.");
    var items = new ArrayList<Item>();
    var all = new ArrayList<>(codes);
    all.add("OTHER");
    for (var code : all) {
      var item = catalog.items.get(code);
      items.add(new Item(code, item.get("title"), item.get("guidance"), !code.equals("OTHER")));
    }
    return new Preview(catalog.version, market, type, incident, items);
  }

  public void snapshot(UUID claim, Map<String, Object> policy, Map<String, Object> body) {
    var p = template(policy, Data.text(body, "incidentType", 32));
    if (!p.version.equals(Data.text(body, "checklistVersion", 80)))
      throw ApiException.conflict("Checklist guidance changed. Refresh the preview.");
    if (!(body.get("documentDeclarations") instanceof List<?> declarations))
      throw ApiException.invalid("Declare each required document.");
    Map<String, String> intents = new HashMap<>();
    for (var entry : declarations) {
      if (!(entry instanceof Map<?, ?> m)
          || !(m.get("code") instanceof String code)
          || !(m.get("intent") instanceof String intent)
          || !Set.of("UPLOAD_NOW", "UPLOAD_LATER").contains(intent)
          || intents.put(code, intent) != null)
        throw ApiException.invalid("Invalid or repeated document declaration.");
    }
    if (!intents
        .keySet()
        .equals(
            p.items.stream()
                .filter(Item::required)
                .map(Item::code)
                .collect(java.util.stream.Collectors.toSet())))
      throw ApiException.invalid("Declare exactly one intent for each required document.");
    d.db.update(
        "update claim set incident_type=?,checklist_version=? where id=?",
        p.incidentType,
        p.version,
        claim);
    int ordinal = 0;
    for (var i : p.items)
      d.db.update(
          "insert into document_requirement(id,claim_id,ordinal,code,title,guidance,required,deferred) values(?,?,?,?,?,?,?,?)",
          UUID.randomUUID(),
          claim,
          ordinal++,
          i.code,
          i.title,
          i.guidance,
          i.required,
          "UPLOAD_LATER".equals(intents.get(i.code)));
  }
}
