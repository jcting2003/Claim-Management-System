package com.example.claims.communication;

import com.example.claims.claims.ClaimAccess;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageService {
  private final Data d;
  private final ClaimAccess access;

  public MessageService(Data d, ClaimAccess access) {
    this.d = d;
    this.access = access;
  }

  private void check(Actor a, UUID claim, String visibility) {
    access.read(a, claim);
    if (visibility.equals("INTERNAL") && a.claimant()) throw ApiException.forbidden();
  }

  public Map<String, Object> list(Actor a, UUID claim, String visibility, int page, int size) {
    check(a, claim, visibility);
    return d.page(
        "select id,author_id,body,created_at from message where claim_id=? and visibility=? order by created_at,id",
        List.of(claim, visibility),
        page,
        size);
  }

  @Transactional
  public Map<String, Object> post(Actor a, UUID claim, String visibility, Map<String, Object> b) {
    check(a, claim, visibility);
    UUID id = UUID.randomUUID();
    d.db.update(
        "insert into message(id,claim_id,author_id,visibility,body) values(?,?,?,?,?)",
        id,
        claim,
        a.id(),
        visibility,
        Data.text(b, "body", 5000));
    return Data.camel(d.one("select id,author_id,body,created_at from message where id=?", id));
  }
}
