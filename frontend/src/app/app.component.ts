import {
  Component,
  inject,
  signal,
  computed,
  effect,
  OnInit,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { ApiService } from "./api.service";
import {
  Actor,
  ClaimSummary,
  Page,
  Policy,
  Officer,
  Workload,
  Exposure,
  Performance,
} from "./models";
import { IconComponent } from "./icon.component";
import { ClaimDetailComponent } from "./claim-detail.component";
import { NewClaimComponent } from "./new-claim.component";
import { NotificationsComponent } from "./notifications.component";
import { statusLabel, nextStep, filterClaims } from "./view-model.mjs";
import { readWorkspace, writeWorkspace } from "./workspace-location.mjs";

@Component({
  selector: "app-root",
  standalone: true,
  imports: [
    CommonModule,
    FormsModule,
    IconComponent,
    ClaimDetailComponent,
    NewClaimComponent,
    NotificationsComponent,
  ],
  templateUrl: "./app.component.html",
})
export class AppComponent implements OnInit {
  focusRequirement = signal<string | null>(null);
  selectedTab = signal("overview");
  private api = inject(ApiService);
  private generation = 0;
  private loadSequence = 0;
  actor = signal<Actor | null>(null);
  loading = signal(true);
  switching = signal(true);
  error = signal("");
  toast = signal("");
  screen = signal("claims");
  mobileNav = signal(false);
  help = signal(false);
  market = signal("th");
  demoRole = signal("manager");
  search = signal("");
  status = signal("");
  assignment = signal("");
  page = signal(0);
  pageSize = 10;
  claims = signal<Page<ClaimSummary>>({
    items: [],
    page: 0,
    size: 10,
    totalElements: 0,
    totalPages: 0,
  });
  policies = signal<Policy[]>([]);
  officers = signal<Officer[]>([]);
  workload = signal<Workload>({ statuses: [] });
  exposures = signal<Exposure[]>([]);
  performance = signal<Performance | null>(null);
  selected = signal<string | null>(null);
  newClaim = signal(false);
  chosenPolicy = signal("");
  savingOfficer = signal("");
  statusLabel = statusLabel;
  nextStep = nextStep;
  rows = computed(() => filterClaims(this.claims().items, this.search()));
  isClaimant = computed(() => this.actor()?.role === "CLAIMANT");
  isManager = computed(() => this.actor()?.role === "MANAGER");
  roleLabel = computed(() =>
    this.actor()?.role === "MANAGER"
      ? "Team manager"
      : this.actor()?.role === "OFFICER"
        ? "Claims officer"
        : "Policyholder",
  );
  activeCount = computed(() =>
    this.workload()
      .statuses.filter((x) =>
        ["SUBMITTED", "UNDER_REVIEW", "INFORMATION_NEEDED"].includes(x.status),
      )
      .reduce((n, x) => n + Number(x.count), 0),
  );
  unassignedCount = computed(() =>
    this.workload().statuses.reduce((n, x) => n + Number(x.unassigned), 0),
  );
  marketName = computed(
    () =>
      ({
        th: "Thailand",
        hk: "Hong Kong SAR",
        id: "Indonesia",
        nz: "New Zealand",
        kr: "South Korea",
        tw: "Taiwan",
      })[this.market()] ?? "Thailand",
  );
  stats = computed(() => [
    {
      label: "Active claims",
      value: this.activeCount(),
      icon: "claims",
      tone: "blue",
      caption: "Across your team",
    },
    {
      label: "In review",
      value: this.count("UNDER_REVIEW"),
      icon: "search",
      tone: "violet",
      caption: "Assessment in progress",
    },
    {
      label: "Information needed",
      value: this.count("INFORMATION_NEEDED"),
      icon: "message",
      tone: "amber",
      caption: "Waiting for a response",
    },
    {
      label: "Awaiting payment",
      value: this.count("APPROVED"),
      icon: "clock",
      tone: "green",
      caption: "With the payments team",
    },
  ]);
  constructor() {
    effect(() => {
      if (this.switching() || !this.actor()) return;
      const location = {
        market: this.market(),
        role: this.demoRole(),
        screen: this.screen(),
        status: this.status(),
        assignment: this.assignment(),
        page: this.page(),
        search: this.search(),
        claimId: this.selected(),
        claimTab: this.selectedTab(),
      };
      try {
        writeWorkspace(localStorage, location);
      } catch {
        /* Storage can be disabled by the browser. */
      }
    });
  }
  ngOnInit() {
    let saved: ReturnType<typeof readWorkspace>;
    try {
      saved = readWorkspace(localStorage);
    } catch {
      saved = readWorkspace(null);
    }
    this.market.set(saved.market);
    this.demoRole.set(saved.role);
    void this.enter(saved);
  }
  count(status: string) {
    return Number(
      this.workload().statuses.find((s) => s.status === status)?.count ?? 0,
    );
  }
  async enter(restore?: ReturnType<typeof readWorkspace>) {
    if (this.switching() && this.actor()) return;
    const generation = ++this.generation;
    this.switching.set(true);
    this.loading.set(true);
    this.actor.set(null);
    this.selected.set(null);
    this.selectedTab.set("overview");
    this.newClaim.set(false);
    this.error.set("");
    this.screen.set("claims");
    this.search.set("");
    this.status.set("");
    this.page.set(0);
    this.claims.set({
      items: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 0,
    });
    this.policies.set([]);
    this.officers.set([]);
    this.workload.set({ statuses: [] });
    this.exposures.set([]);
    this.performance.set(null);
    try {
      const actor = await this.api.selectDemoAccount(`${this.market()}.${this.demoRole()}`);
      if (generation !== this.generation) return;
      this.actor.set(actor);
      this.assignment.set(actor.role === "OFFICER" ? "mine" : "");
      if (restore) {
        this.screen.set(restore.screen);
        this.status.set(restore.status);
        this.assignment.set(restore.assignment);
        this.page.set(restore.page);
        this.search.set(restore.search);
        this.selectedTab.set(restore.claimTab);
        this.selected.set(restore.claimId);
      }
      await this.load();
    } catch (e) {
      this.error.set(this.message(e));
    } finally {
      if (generation === this.generation) {
        this.switching.set(false);
        this.loading.set(false);
      }
    }
  }
  async load() {
    const generation = this.generation;
    const sequence = ++this.loadSequence;
    this.loading.set(true);
    this.error.set("");
    try {
      const params = new URLSearchParams({
        page: String(this.page()),
        size: String(this.pageSize),
      });
      if (this.status()) params.set("status", this.status());
      if (this.assignment()) params.set("assignment", this.assignment());
      const [claims, policies, workload, exposure, performance] =
        await Promise.all([
          this.api.get<Page<ClaimSummary>>("/claims?" + params),
          this.isClaimant()
            ? this.api.get<Page<Policy>>("/policies?size=100")
            : Promise.resolve(null),
          !this.isClaimant()
            ? this.api.get<Workload>("/teams/me/workload")
            : Promise.resolve(null),
          this.isManager()
            ? this.api.get<Exposure[]>("/teams/me/exposure")
            : Promise.resolve([]),
          !this.isClaimant()
            ? this.api.get<Performance>("/teams/me/performance")
            : Promise.resolve(null),
        ]);
      if (generation !== this.generation || sequence !== this.loadSequence)
        return;
      if (this.page() > 0 && this.page() >= claims.totalPages) {
        this.page.set(Math.max(0, claims.totalPages - 1));
        await this.load();
        return;
      }
      this.claims.set(claims);
      this.policies.set(policies?.items ?? []);
      this.workload.set(workload ?? { statuses: [] });
      this.officers.set(workload?.officers ?? []);
      this.exposures.set(exposure);
      this.performance.set(performance);
    } catch (e) {
      if (generation === this.generation && sequence === this.loadSequence)
        this.error.set(this.message(e));
    } finally {
      if (generation === this.generation && sequence === this.loadSequence)
        this.loading.set(false);
    }
  }
  navigate(screen: string) {
    this.screen.set(screen);
    this.mobileNav.set(false);
  }
  setStatus(status: string) {
    this.status.set(status);
    this.page.set(0);
    void this.load();
  }
  setAssignment(value: string) {
    this.assignment.set(value);
    this.page.set(0);
    void this.load();
  }
  changePage(delta: number) {
    this.page.update((p) => p + delta);
    void this.load();
  }
  startClaim(policyId = "") {
    this.chosenPolicy.set(policyId);
    this.newClaim.set(true);
  }
  created(id: string) {
    this.newClaim.set(false);
    this.notify("Your claim has been submitted.");
    this.selectedTab.set("documents");
    this.selected.set(id);
    void this.load();
  }
  updated() {
    void this.load();
  }
  notify(text: string) {
    this.toast.set(text);
    setTimeout(() => this.toast.set(""), 4500);
  }
  message(e: unknown) {
    return e instanceof Error
      ? e.message
      : "Something went wrong. Please try again.";
  }
  officerName(o: Officer) {
    return o.displayName.split(".").at(-1) === "motor"
      ? "Motor specialist"
      : o.displayName.split(".").at(-1) === "property"
        ? "Property specialist"
        : "Trainee officer";
  }
  async saveCapacity(o: Officer, value: string) {
    this.savingOfficer.set(o.id);
    this.error.set("");
    try {
      await this.api.send(`/teams/me/officers/${o.id}/capacity`, "PATCH", {
        capacity: Number(value),
        reason: "Capacity updated in team workspace.",
      });
      await this.load();
      this.notify("Officer capacity updated.");
    } catch (e) {
      this.error.set(this.message(e));
    } finally {
      this.savingOfficer.set("");
    }
  }
  async capability(o: Officer, type: string, readiness: string) {
    this.savingOfficer.set(o.id);
    this.error.set("");
    try {
      await this.api.send(
        `/teams/me/officers/${o.id}/capabilities/${type}`,
        "PUT",
        {
          readiness: readiness === "QUALIFIED" ? "IN_TRAINING" : "QUALIFIED",
          reason: "Qualification reviewed by team manager.",
        },
      );
      await this.load();
      this.notify("Qualification updated.");
    } catch (e) {
      this.error.set(this.message(e));
    } finally {
      this.savingOfficer.set("");
    }
  }
}
