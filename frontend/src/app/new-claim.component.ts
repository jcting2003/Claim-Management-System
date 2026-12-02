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
import { Policy } from "./models";
import { IconComponent } from "./icon.component";
import { validateDocuments, submitWithDocuments } from "./submission.mjs";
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
    documents: { file: File; status: string; error: string }[];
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
  selectFiles(event: Event) {
    const input = event.target as HTMLInputElement;
    if (this.busy() || this.draft.claim) {
      input.value = "";
      return;
    }
    const files = [
      ...this.draft.documents.map((d) => d.file),
      ...Array.from(input.files ?? []),
    ];
    const error = validateDocuments(files);
    this.fileError.set(error);
    if (!error) {
      this.draft.documents = files.map((file) => ({
        file,
        status: "queued",
        error: "",
      }));
      this.documents.set([...this.draft.documents]);
    }
    input.value = "";
  }
  removeFile(index: number) {
    if (this.busy() || this.draft.claim) return;
    this.draft.documents.splice(index, 1);
    this.documents.set([...this.draft.documents]);
    this.fileError.set("");
  }
  hasFailedFiles() {
    return this.documents().some((d) => d.status === "failed");
  }
  async uploadDocuments(
    create: () => Promise<{ id: string; reference?: string }>,
  ) {
    this.busy.set(true);
    try {
      const complete = await submitWithDocuments(
        this.draft,
        create,
        (id: string, file: File) => this.api.upload(id, file),
        () => {
          this.submittedClaim.set(this.draft.claim);
          this.documents.set([...this.draft.documents]);
        },
      );
      if (complete && this.draft.claim) this.created.emit(this.draft.claim.id);
    } catch (e) {
      this.error.set((e as Error).message);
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
    const body = {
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
