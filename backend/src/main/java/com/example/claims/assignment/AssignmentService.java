package com.example.claims.assignment;

import com.example.claims.common.*;
import java.util.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssignmentService {
  private final Data d;

  public AssignmentService(Data d) {
    this.d = d;
  }

  public void assign(UUID team, UUID claim) {
    assign(team, claim, true);
  }

  private void assign(UUID team, UUID claim, boolean initialSubmission) {
    d.db.queryForList("select id from team where id=? for update", team);
    var c = d.one("select * from claim where id=? for update", claim);
    if (c.get("assignee_id") != null) return;
    var candidates =
        d.db.queryForList(
            """
            select p.user_id from officer_profile p join app_user u on u.id=p.user_id
            join officer_capability cap on cap.officer_id=p.user_id and cap.claim_type=? and cap.readiness='QUALIFIED'
            cross join lateral (select count(*) as n from claim c where c.assignee_id=p.user_id and c.status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED')) load
            where u.team_id=? and u.active and load.n<p.capacity
            order by (p.primary_specialism=?) desc,load.n,p.last_assigned_at nulls first,p.user_id limit 1
            """,
            c.get("claim_type"),
            team,
            c.get("claim_type"));
    if (candidates.isEmpty()) return;
    UUID officer = (UUID) candidates.getFirst().get("user_id");
    d.db.update(
        "update claim set assignee_id=?, version=version+?, updated_at=now() where id=?",
        officer,
        initialSubmission ? 0 : 1,
        claim);
    d.db.update("update officer_profile set last_assigned_at=now() where user_id=?", officer);
    d.audit(claim, team, null, "ASSIGNED", "Assigned to a qualified officer.", "INTERNAL");
  }

  @Scheduled(fixedDelay = 30000, initialDelay = 30000)
  @Transactional
  public void sweep() {
    // Bound each queue separately: an ineligible motor backlog cannot starve property or another
    // market.
    for (var team : d.db.queryForList("select id from team order by id")) {
      for (String type : List.of("MOTOR", "PROPERTY")) {
        for (var row :
            d.db.queryForList(
                "select id from claim where team_id=? and claim_type=? and assignee_id is null and status='SUBMITTED' order by created_at,id limit 100",
                team.get("id"),
                type)) assign((UUID) team.get("id"), (UUID) row.get("id"), false);
      }
    }
  }
}
