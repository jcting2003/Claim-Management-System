package com.example.claims.reporting;

import com.example.claims.assignment.TeamService;
import com.example.claims.common.*;
import com.example.claims.identity.Actor;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class ReportingService {
  private final Data d;
  private final TeamService team;

  public ReportingService(Data d, TeamService team) {
    this.d = d;
    this.team = team;
  }

  private void staff(Actor a) {
    if (a.claimant()) throw ApiException.forbidden();
  }

  public Map<String, Object> workload(Actor a) {
    staff(a);
    Map<String, Object> result = new LinkedHashMap<>();
    result.put(
        "statuses",
        d
            .db
            .queryForList(
                "select status,count(*) as count,count(*) filter(where assignee_id is null) as unassigned from claim where team_id=? group by status order by status",
                a.teamId())
            .stream()
            .map(Data::camel)
            .toList());
    if (a.manager()) result.put("officers", team.officers(a));
    return result;
  }

  public List<Map<String, Object>> exposure(Actor a) {
    a.require("MANAGER");
    return d
        .db
        .queryForList(
            """
        select currency,coalesce(sum(estimated_amount) filter(where status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED')),0) estimated_outstanding,
        coalesce(sum(approved_amount) filter(where status='APPROVED'),0) approved_unpaid,
        count(*) filter(where status in ('SUBMITTED','UNDER_REVIEW','INFORMATION_NEEDED') and estimated_amount is null) unestimated_count
        from claim where team_id=? group by currency order by currency
        """,
            a.teamId())
        .stream()
        .map(Data::camel)
        .toList();
  }

  public Map<String, Object> performance(Actor a, Instant from, Instant to) {
    staff(a);
    if (to == null) to = Instant.now();
    if (from == null) from = to.minus(Duration.ofDays(30));
    if (!from.isBefore(to) || Duration.between(from, to).compareTo(Duration.ofDays(366)) > 0)
      throw ApiException.invalid("Reporting window must be positive and at most 366 days.");
    return Data.camel(
        d.one(
            """
        select count(*) filter(where approved_amount is not null) approved_count,
        count(*) filter(where status='REJECTED') rejected_count,count(*) decided_count,
        avg(extract(epoch from (decided_at-created_at))/3600) average_decision_duration_hours
        from claim where team_id=? and decided_at>=? and decided_at<?
        """,
            a.teamId(),
            Timestamp.from(from),
            Timestamp.from(to)));
  }
}
