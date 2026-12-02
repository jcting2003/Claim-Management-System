package com.example.claims.identity;

import com.example.claims.common.Data;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("local")
public class DemoData implements ApplicationRunner {
  private final Data d;
  private final PasswordEncoder passwords;

  public DemoData(Data d, PasswordEncoder passwords) {
    this.d = d;
    this.passwords = passwords;
  }

  public static UUID id(String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    String hash = passwords.encode("DemoPass123!");
    String[][] markets = {
      {"HK", "Hong Kong SAR", "HKD", "Asia/Hong_Kong"},
      {"ID", "Indonesia", "IDR", "Asia/Jakarta"},
      {"NZ", "New Zealand", "NZD", "Pacific/Auckland"},
      {"KR", "South Korea", "KRW", "Asia/Seoul"},
      {"TW", "Taiwan", "TWD", "Asia/Taipei"},
      {"TH", "Thailand", "THB", "Asia/Bangkok"}
    };
    for (String[] m : markets) {
      d.db.update("insert into market values(?,?,?,?) on conflict do nothing", (Object[]) m);
      UUID team = id("team-" + m[0]);
      d.db.update(
          "insert into team values(?,?,?) on conflict do nothing", team, m[0], m[1] + " Claims");
      String prefix = m[0].toLowerCase();
      user(prefix + ".claimant", "CLAIMANT", null, hash);
      user(prefix + ".other", "CLAIMANT", null, hash);
      user(prefix + ".manager", "MANAGER", team, hash);
      for (String type : List.of("MOTOR", "PROPERTY")) {
        String login = prefix + "." + type.toLowerCase();
        user(login, "OFFICER", team, hash);
        d.db.update(
            "insert into officer_profile(user_id,primary_specialism) values(?,?) on conflict do nothing",
            id(login),
            type);
        for (String capability : List.of("MOTOR", "PROPERTY"))
          d.db.update(
              "insert into officer_capability values(?,?,'QUALIFIED') on conflict do nothing",
              id(login),
              capability);
        d.db.update(
            "insert into policy values(?,?,?,?,?,?, '2026-01-01T00:00:00Z','2027-01-01T00:00:00Z',?,?) on conflict do nothing",
            id(prefix + "-" + type),
            "DEMO-" + m[0] + "-" + type,
            id(prefix + ".claimant"),
            m[0],
            type,
            m[2],
            type.equals("MOTOR") ? "Fictional family vehicle" : "Fictional family residence",
            "Fictional demonstration cover. Officer assessment required; this is not an insurance product.");
      }
      String trainee = prefix + ".trainee";
      user(trainee, "OFFICER", team, hash);
      d.db.update(
          "insert into officer_profile(user_id,primary_specialism) values(?,'MOTOR') on conflict do nothing",
          id(trainee));
      for (String type : List.of("MOTOR", "PROPERTY"))
        d.db.update(
            "insert into officer_capability values(?,?,'IN_TRAINING') on conflict do nothing",
            id(trainee),
            type);
    }
  }

  private void user(String login, String role, UUID team, String hash) {
    d.db.update(
        "insert into app_user(id,login,password_hash,display_name,role,team_id) values(?,?,?,?,?,?) on conflict do nothing",
        id(login),
        login,
        hash,
        login,
        role,
        team);
  }
}
