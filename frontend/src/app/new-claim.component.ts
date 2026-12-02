import {
  AfterViewInit,
  Component,
  ElementRef,
  EventEmitter,
  Input,
  Output,
  ViewChild,
  inject,
  signal,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { FormsModule } from "@angular/forms";
import { ApiService } from "./api.service";
import { declarations } from "./checklist-model.mjs";
import { Checklist, ChecklistPreview, Policy } from "./models";
import { IconComponent } from "./icon.component";
import {
  validateDocuments,
  submitWithDocuments,
  checklistUploader,
} from "./submission.mjs";
@Component({
  selector: "new-claim",
  standalone: true,
  imports: [CommonModule, FormsModule, IconComponent],
  templateUrl: "./new-claim.component.html",
})
export class NewClaimComponent implements AfterViewInit {
  @Input() policies: Policy[] = [];
  @Input() policyId = "";
  @Output() closed = new EventEmitter<void>();
  @Output() created = new EventEmitter<string>();
  @ViewChild("dialog") dialog!: ElementRef<HTMLDialogElement>;
  private api = inject(ApiService);
  private key = crypto.randomUUID();
  private previousBody = "";
  draft: {
    claim: { id: string; reference?: string } | null;
    documents: {
      file: File;
      code: string;
      key: string;
      status: string;
      error: string;
    }[];
  } = { claim: null, documents: [] };
  documents = signal<typeof this.draft.documents>([]);
  submittedClaim = signal<typeof this.draft.claim>(null);
  fileError = signal("");
  incident = "";
  location = "";
  description = "";
  busy = signal(false);
  error = signal("");
  ngAfterViewInit() {
    this.dialog.nativeElement.showModal();
  }
  dismiss(event?: Event) {
    if (this.busy()) {
      event?.preventDefault();
      return;
    }
    if (this.draft.claim) this.created.emit(this.draft.claim.id);
    else this.closed.emit();
  }
  category = "";
  preview = signal<ChecklistPreview | null>(null);
  deferred: Record<string, boolean> = {};
  explanations: Record<string, string> = {};
  pendingNotes = new Map<string, string>();
  private sequence = 0;
  private conflictedPreviewVersion?: string;
  categories() {
    return this.policies.find((p) => p.id === this.policyId)?.claimType ===
      "MOTOR"
      ? ["COLLISION", "THEFT", "GLASS", "OTHER"]
      : ["FIRE", "FLOOD", "THEFT", "OTHER"];
  }
  async selection(event: Event, policy: boolean) {
    const input = event.target as HTMLSelectElement;
    if (
      (this.documents().length ||
        Object.values(this.deferred).some(Boolean) ||
        Object.values(this.explanations).some(Boolean)) &&
      !confirm(
        "Clear selected documents and deferrals to change the checklist?",
      )
    ) {
      input.value = policy ? this.policyId : this.category;
      return;
    }
    this.conflictedPreviewVersion = undefined;
    this.explanations = {};
    this.deferred = {};
    this.draft.documents = [];
    this.documents.set([]);
    this.fileError.set("");
    if (policy) {
      this.policyId = input.value;
      this.category = "";
    } else this.category = input.value;
    await this.loadPreview();
  }
  async loadPreview() {
    const seq = ++this.sequence;
    this.preview.set(null);
    this.error.set("");
    if (!this.category || !this.policyId) return;
    try {
      const p = await this.api.get<ChecklistPreview>(
        `/policies/${this.policyId}/document-checklist?incidentType=${this.category}`,
      );
      if (seq !== this.sequence) return;
      if (
        this.conflictedPreviewVersion !== undefined &&
        this.conflictedPreviewVersion !== p.version
      ) {
        this.draft.documents = [];
        this.documents.set([]);
        this.deferred = {};
        this.explanations = {};
        this.error.set(
          "Document guidance changed. Review the updated checklist and select your documents again.",
        );
      }
      this.conflictedPreviewVersion = undefined;
      this.preview.set(p);
    } catch (e) {
      if (seq === this.sequence) this.error.set((e as Error).message);
    }
  }
  selectFiles(event: Event, code: string) {
    const input = event.target as HTMLInputElement;
    const files = Array.from(input.files ?? []);
    input.value = "";
    const error = validateDocuments([
      ...this.documents()
        .filter((d) => d.code === code)
        .map((d) => d.file),
      ...files,
    ]);
    this.fileError.set(error);
    if (error || !files.length) return;
    this.deferred[code] = false;
    delete this.explanations[code];
    this.draft.documents.push(
      ...files.map((file) => ({
        file,
        code,
        key: crypto.randomUUID(),
        status: "queued",
        error: "",
      })),
    );
    this.documents.set([...this.draft.documents]);
  }
  requirementTitle(code: string) {
    return (
      this.preview()?.items.find((item) => item.code === code)?.title ?? code
    );
  }
  hasFiles(code: string) {
    return this.documents().some((d) => d.code === code);
  }
  removeFile(index: number) {
    if (this.busy() || this.draft.claim) return;
    this.draft.documents.splice(index, 1);
    this.documents.set([...this.draft.documents]);
    this.fileError.set("");
  }
  hasFailedFiles() {
    return (
      this.pendingNotes.size > 0 ||
      this.documents().some((d) => d.status === "failed")
    );
  }
  async uploadDocuments(
    create: () => Promise<{ id: string; reference?: string }>,
  ) {
    this.busy.set(true);
    try {
      const complete = await submitWithDocuments(
        this.draft,
        create,
        checklistUploader(this.api),
        () => {
          this.submittedClaim.set(this.draft.claim);
          this.documents.set([...this.draft.documents]);
        },
      );
      const claim = this.draft.claim;
      if (claim) {
        for (const [code, reason] of this.pendingNotes) {
          const root = "/claims/" + claim.id + "/document-checklist";
          const list = await this.api.get<Checklist>(root);
          const row = list.items.find((i) => i.code === code);
          if (!row || !row.deferred)
            throw Error(
              "The deferral changed. Open claim documents to review it.",
            );
          if (row.deferReason !== reason)
            await this.api.send(
              root + "/" + row.id + "/deferral",
              "PUT",
              { deferred: true, reason },
              list.version,
            );
          this.pendingNotes.delete(code);
        }
        if (complete) this.created.emit(claim.id);
      }
    } catch (e) {
      if (!this.draft.claim && (e as { status: number }).status === 409) {
        this.conflictedPreviewVersion = this.preview()?.version;
        await this.loadPreview();
        if (!this.error()) this.error.set((e as Error).message);
        return;
      }
      this.error.set(
        (this.draft.claim && this.pendingNotes.size
          ? "Your claim is saved. A deferral explanation could not be confirmed. Retry unfinished updates or open claim documents. "
          : "") + (e as Error).message,
      );
    } finally {
      this.busy.set(false);
    }
  }
  async submit() {
    if (this.busy()) return;
    this.error.set("");
    if (this.draft.claim) {
      await this.uploadDocuments(async () => this.draft.claim!);
      return;
    }
    const date = new Date(this.incident);
    if (
      !this.location.trim() ||
      !this.description.trim() ||
      !Number.isFinite(date.getTime())
    ) {
      this.error.set("Please complete the incident details.");
      return;
    }
    if (date.getTime() > Date.now()) {
      this.error.set("The incident date cannot be in the future.");
      return;
    }
    const preview = this.preview();
    const intents =
      preview && declarations(preview.items, this.documents(), this.deferred);
    if (!preview || !intents) {
      this.error.set(
        "Choose a file or select upload later for each required document.",
      );
      return;
    }
    this.pendingNotes = new Map(
      Object.entries(this.explanations)
        .filter(([code, note]) => this.deferred[code] && note.trim())
        .map(([code, note]) => [code, note.trim()]),
    );
    const body = {
      incidentType: this.category,
      checklistVersion: preview.version,
      documentDeclarations: intents,
      policyId: this.policyId,
      incidentAt: date.toISOString(),
      location: this.location.trim(),
      description: this.description.trim(),
    };
    const serialized = JSON.stringify(body);
    if (this.previousBody && this.previousBody !== serialized)
      this.key = crypto.randomUUID();
    this.previousBody = serialized;
    await this.uploadDocuments(() =>
      this.api.send<{ id: string; reference: string }>(
        "/claims",
        "POST",
        body,
        undefined,
        this.key,
      ),
    );
  }
}
