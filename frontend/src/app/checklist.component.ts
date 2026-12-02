import {
  AfterViewInit,
  Component,
  ElementRef,
  EventEmitter,
  Input,
  Output,
  inject,
  signal,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { ApiService, ApiError } from "./api.service";
import { Checklist, ChecklistItem, Evidence } from "./models";
import { uploadEvidence } from "./checklist-model.mjs";
import { validateDocuments } from "./submission.mjs";
type Action = "upload" | "ACCEPT" | "REJECT" | "waiver" | "deferral";
interface Form {
  action: Action;
  item: ChecklistItem;
  target?: Evidence;
  file?: File;
  version: number;
  key: string;
  reason: string;
  submittedReason?: string;
}
@Component({
  selector: "claim-checklist",
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: "./checklist.component.html",
})
export class ChecklistComponent implements AfterViewInit {
  @Input({ required: true }) list!: Checklist;
  @Input() active = false;
  @Input() claimant = false;
  @Input() focusId: string | null = null;
  @Output() editing = new EventEmitter<boolean>();
  @Output() saving = new EventEmitter<boolean>();
  @Output() changed = new EventEmitter<void>();
  @Output() ask = new EventEmitter<{ title: string; filename?: string }>();
  private api = inject(ApiService);
  private host: ElementRef<HTMLElement> = inject(ElementRef);
  form = signal<Form | null>(null);
  busy = signal(false);
  error = signal("");
  stale = signal(false);
  labels: Record<string, string> = {
    NEEDED: "Needed",
    DEFERRED: "Will upload later",
    PENDING: "Awaiting review",
    REJECTED: "Replacement needed",
    ACCEPTED: "Accepted",
    WAIVED: "Not required (waived)",
  };
  ngAfterViewInit() {
    if (this.focusId) {
      const target = this.host.nativeElement.querySelector<HTMLElement>(
        '[id="item-' + CSS.escape(this.focusId) + '"]',
      );
      target?.focus();
    }
  }
  start(action: Action, item: ChecklistItem, target?: Evidence, file?: File) {
    this.error.set("");
    this.stale.set(false);
    this.form.set({
      action,
      item,
      target,
      file,
      key: crypto.randomUUID(),
      version: this.list.version,
      reason: "",
    });
    this.editing.emit(true);
  }
  cancel() {
    this.form.set(null);
    this.error.set("");
    this.stale.set(false);
    this.editing.emit(false);
  }
  choose(event: Event, item: ChecklistItem, target?: Evidence) {
    const input = event.target as HTMLInputElement,
      file = input.files?.[0];
    input.value = "";
    if (!file) return;
    const err = validateDocuments([file]);
    if (err) {
      this.error.set(err);
      return;
    }
    this.start("upload", item, target, file);
  }
  reasonRequired(f: Form) {
    return (
      f.action === "REJECT" ||
      f.action === "waiver" ||
      (f.action === "ACCEPT" && f.target?.reviewStatus !== "PENDING")
    );
  }
  currentCount(item: ChecklistItem) {
    return item.files.filter((f) => f.current).length;
  }
  filename(item: ChecklistItem, id: string) {
    return item.files.find((f) => f.id === id)?.originalName;
  }
  reload() {
    this.cancel();
    this.changed.emit();
  }
  async save() {
    const f = this.form();
    if (!f || this.busy() || this.stale()) return;
    const reason = f.reason.trim();
    if (this.reasonRequired(f) && !reason) {
      this.error.set("Enter a reason before saving.");
      return;
    }
    if (f.submittedReason !== undefined && f.submittedReason !== reason)
      f.key = crypto.randomUUID();
    f.submittedReason = reason;
    this.busy.set(true);
    this.saving.emit(true);
    this.error.set("");
    const root = "/claims/" + this.list.id;
    try {
      if (f.action === "upload")
        await uploadEvidence(this.api, this.list.id, f);
      else if (f.action === "waiver" || f.action === "deferral") {
        const waiver = f.action === "waiver";
        await this.api.send(
          root + "/document-checklist/" + f.item.id + "/" + f.action,
          waiver ? "POST" : "PUT",
          waiver
            ? { waived: !f.item.waived, reason }
            : { deferred: !f.item.deferred, reason },
          f.version,
          f.key,
        );
      } else
        await this.api.send(
          root + "/attachments/" + f.target!.id + "/review",
          "POST",
          { decision: f.action, reason },
          f.version,
          f.key,
        );
      this.cancel();
      this.changed.emit();
    } catch (e) {
      this.error.set((e as Error).message);
      this.stale.set(e instanceof ApiError && e.status === 412);
    } finally {
      this.busy.set(false);
      this.saving.emit(false);
    }
  }
}
