import {
  AfterViewInit,
  Component,
  ElementRef,
  EventEmitter,
  Input,
  Output,
  ViewChild,
  OnDestroy,
  inject,
  signal,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { ApiService } from "./api.service";
import {
  Actor,
  Claim,
  Message,
  Timeline,
  Checklist,
  Page,
  Officer,
} from "./models";
import { IconComponent } from "./icon.component";
import { statusLabel, mayDecide } from "./view-model.mjs";
import { readPages } from "./pagination.mjs";
import { ChecklistComponent } from "./checklist.component";
import { questionDraft } from "./checklist-model.mjs";
@Component({
  selector: "claim-detail",
  standalone: true,
  imports: [CommonModule, FormsModule, IconComponent, ChecklistComponent],
  templateUrl: "./claim-detail.component.html",
})
export class ClaimDetailComponent implements AfterViewInit, OnDestroy {
  @Input({ required: true }) claimId!: string;
  @Input({ required: true }) actor!: Actor;
  @Input() requirementId: string | null = null;
  @Input() initialTab = "overview";
  @Output() closed = new EventEmitter<void>();
  @Output() changed = new EventEmitter<void>();
  @Output() tabChanged = new EventEmitter<string>();
  @ViewChild("dialog") dialog!: ElementRef<HTMLDialogElement>;
  private api = inject(ApiService);
  private timer?: ReturnType<typeof setInterval>;
  private alive = true;
  private key = crypto.randomUUID();
  private lastPayload = "";
  private loadSequence = 0;
  private actionVersion = 0;
  private readIds = new Set<string>();
  claim = signal<Claim | null>(null);
  messages = signal<Message[]>([]);
  timeline = signal<Timeline[]>([]);
  checklist = signal<Checklist | null>(null);
  documentEditing = false;
  notes = signal<Message[]>([]);
  officers = signal<Officer[]>([]);
  busy = signal(false);
  loading = signal(false);
  error = signal("");
  notice = signal("");
  tab = signal("overview");
  action = "";
  text = "";
  amount = "";
  officerId = "";
  message = "";
  internal = false;
  statusLabel = statusLabel;
  mayDecide = mayDecide;
  ngAfterViewInit() {
    this.tab.set(this.initialTab);
    this.dialog.nativeElement.showModal();
    void this.load();
    this.timer = setInterval(() => {
      if (
        !document.hidden &&
        !this.busy() &&
        !this.action &&
        !this.documentEditing
      )
        void this.load(true);
    }, 15000);
  }
  ngOnDestroy() {
    this.alive = false;
    clearInterval(this.timer);
  }
  dismiss(event?: Event) {
    if (this.busy()) {
      event?.preventDefault();
      return;
    }
    this.closed.emit();
  }
  async load(quiet = false) {
    if (quiet && this.loading()) return;
    const sequence = ++this.loadSequence;
    this.loading.set(true);
    if (!quiet) this.error.set("");
    try {
      const root = "/claims/" + this.claimId;
      const [claim, messages, timeline, checklist, notes, officers] =
        await Promise.all([
          this.api.get<Claim>(root),
          readPages((page: number) =>
            this.api.get<Page<Message>>(
              root + "/messages?size=100&page=" + page,
            ),
          ),
          readPages((page: number) =>
            this.api.get<Page<Timeline>>(
              root + "/timeline?size=100&page=" + page,
            ),
          ),
          this.api.get<Checklist>(root + "/document-checklist"),
          this.actor.role !== "CLAIMANT"
            ? readPages((page: number) =>
                this.api.get<Page<Message>>(
                  root + "/internal-notes?size=100&page=" + page,
                ),
              )
            : Promise.resolve(null),
          this.actor.role === "MANAGER"
            ? this.api.get<Officer[]>("/teams/me/officers")
            : Promise.resolve([]),
        ]);
      if (!this.alive || sequence !== this.loadSequence) return;
      // A poll that started before the form opened must not replace its reviewed snapshot.
      if (quiet && (this.action || this.documentEditing)) return;
      const prior = this.claim();
      if (quiet && prior) {
        const known = new Set(this.messages().map((m) => m.id));
        if (
          messages.some(
            (m: Message) => !known.has(m.id) && m.authorId !== this.actor.id,
          )
        )
          this.notice.set("New reply received. Open Conversation to read it.");
        else if (
          prior.openInformationRequest?.id !== claim.openInformationRequest?.id
        )
          this.notice.set("There is a new update to the information request.");
      }
      this.claim.set(claim);
      this.messages.set(messages);
      this.timeline.set(timeline);
      this.checklist.set(checklist);
      this.notes.set(notes ?? []);
      this.officers.set(officers);
      void this.markSeen();
      if (prior && prior.version !== claim.version) this.changed.emit();
    } catch (e) {
      if (this.alive && sequence === this.loadSequence)
        this.error.set((e as Error).message);
    } finally {
      if (sequence === this.loadSequence) this.loading.set(false);
    }
  }
  canReview() {
    const c = this.claim();
    return (
      !!c && this.actor.role === "OFFICER" && c.assigneeId === this.actor.id
    );
  }
  changeTab(value: string) {
    if (this.busy() || value === this.tab()) return;
    this.documentEditing = false;
    this.tab.set(value);
    this.tabChanged.emit(value);
    void this.markSeen();
  }
  async markSeen() {
    const source =
      this.tab() === "messages" && !this.internal
        ? "MESSAGE"
        : ["overview", "documents"].includes(this.tab())
          ? "ACTIVITY"
          : null;
    if (!source || !this.claim()) return;
    const ids = (
      source === "MESSAGE"
        ? this.messages().filter((m) => m.authorId !== this.actor.id)
        : this.tab() === "documents"
          ? (this.checklist()?.events ?? [])
          : this.timeline().filter((t) =>
              ["REQUEST_INFORMATION", "RESPOND"].includes(t.action),
            )
    )
      .map((x) => x.id)
      .filter((id) => !this.readIds.has(source + id));
    for (let offset = 0; offset < ids.length; offset += 100) {
      const batch = ids.slice(offset, offset + 100);
      batch.forEach((id) => this.readIds.add(source + id));
      try {
        await this.api.send("/notifications/seen", "POST", {
          claimId: this.claimId,
          source,
          ids: batch,
        });
        if (this.alive) this.api.notificationsChanged.next();
      } catch {
        batch.forEach((id) => this.readIds.delete(source + id));
      }
    }
  }
  refresh() {
    this.action = "";
    this.notice.set("");
    void this.load();
  }
  evidenceOpen() {
    return ["SUBMITTED", "UNDER_REVIEW", "INFORMATION_NEEDED"].includes(
      this.claim()?.status ?? "",
    );
  }
  approvalVersion() {
    const evidence = this.checklist();
    return evidence && !evidence.approvalBlocked && evidence.version === this.claim()?.version
      ? evidence.version
      : null;
  }
  approvalFormCurrent() {
    return this.approvalVersion() === this.actionVersion;
  }
  begin(action: string) {
    if (this.busy()) return;
    const version = action === "approve" ? this.approvalVersion() : this.claim()?.version;
    if (version == null) return;
    this.actionVersion = version;
    this.action = action;
    this.text = "";
    this.amount = this.claim()?.estimatedAmount ?? "";
    this.error.set("");
    this.notice.set("");
  }
  async act() {
    const c = this.claim();
    if (!c || this.busy()) return;
    const root = "/claims/" + c.id;
    let path = "",
      method = "POST",
      body: unknown = {};
    switch (this.action) {
      case "review":
        path = "/start-review";
        break;
      case "approve":
        if (!this.approvalFormCurrent()) {
          this.error.set("Reload the claim and review the current evidence before approving.");
          return;
        }
        path = "/approve";
        body = { approvedAmount: this.amount, explanation: this.text.trim() };
        break;
      case "reject":
        path = "/reject";
        body = { reason: this.text.trim() };
        break;
      case "request":
        path = "/information-requests";
        body = { question: this.text.trim() };
        break;
      case "respond":
        path =
          "/information-requests/" + c.openInformationRequest?.id + "/response";
        body = { response: this.text.trim(), attachmentIds: [] };
        break;
      case "estimate":
        path = "/estimate";
        method = "PUT";
        body = { amount: this.amount || null, rationale: this.text.trim() };
        break;
      case "reassign":
        path = "/reassign";
        body = { officerId: this.officerId, reason: this.text.trim() };
        break;
      default:
        return;
    }
    const payload = JSON.stringify({ path, body, version: this.actionVersion });
    if (payload !== this.lastPayload) {
      this.key = crypto.randomUUID();
      this.lastPayload = payload;
    }
    this.busy.set(true);
    this.error.set("");
    try {
      await this.api.send(
        root + path,
        method,
        body,
        this.actionVersion,
        this.key,
      );
      this.action = "";
      this.notice.set("Claim updated successfully.");
      await this.load();
      this.changed.emit();
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
  async sendMessage() {
    if (!this.message.trim() || this.busy()) return;
    this.busy.set(true);
    this.error.set("");
    try {
      await this.api.send(
        "/claims/" +
          this.claimId +
          (this.internal ? "/internal-notes" : "/messages"),
        "POST",
        { body: this.message.trim() },
      );
      this.message = "";
      await this.load();
      this.notice.set(this.internal ? "Internal note saved." : "Message sent.");
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
  askQuestion(context: { title: string; filename?: string }) {
    this.message = questionDraft(this.message, context.title, context.filename);
    this.internal = false;
    this.changeTab("messages");
  }
  outstanding() {
    return this.checklist()
      ?.items.filter(
        (i) => i.required && !["ACCEPTED", "WAIVED"].includes(i.status),
      )
      .map((i) => i.title)
      .join(", ");
  }
  title(action: string) {
    return (
      (
        {
          review: "Start this review",
          approve: "Approve claim",
          reject: "Reject claim",
          request: "Request more information",
          respond: "Respond to your claims team",
          estimate: "Update internal estimate",
          reassign: "Reassign claim",
        } as Record<string, string>
      )[action] ?? action
    );
  }
  humanize(value: string) {
    return value
      .toLowerCase()
      .replaceAll("_", " ")
      .replace(/^./, (s) => s.toUpperCase());
  }
}
