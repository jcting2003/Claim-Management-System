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
@Component({
  selector: "new-claim",
  standalone: true,
  imports: [CommonModule, FormsModule, IconComponent],
  template: ` <dialog
    #dialog
    aria-labelledby="new-claim-title"
    class="claim-dialog"
    (cancel)="dismiss($event)"
  >
    <div class="dialog-heading">
      <div>
        <span class="eyebrow">LET’S GET YOU STARTED</span>
        <h2 id="new-claim-title">Make a claim</h2>
      </div>
      <button
        class="icon-button"
        aria-label="Close new claim"
        (click)="dismiss()"
        [disabled]="busy()"
      >
        <ui-icon name="close" />
      </button>
    </div>
    <form (ngSubmit)="submit()">
      <div class="dialog-body">
        <p class="form-intro">
          Tell us what happened. Your claims team will assess your cover and
          guide you through the next steps.
        </p>
        @if (error()) {
          <div class="error-banner" role="alert">{{ error() }}</div>
        }
        <label class="field"
          >Which policy is this for?<select
            name="policy"
            [(ngModel)]="policyId"
            required
          >
            <option value="" disabled>Select a linked policy</option>
            @for (p of policies; track p.id) {
              <option [value]="p.id">
                {{ p.claimType === "MOTOR" ? "Motor" : "Property" }} ·
                {{ p.policyNumber }}
              </option>
            }
          </select></label
        >
        <label class="field"
          >When did it happen?<input
            name="incident"
            type="datetime-local"
            [(ngModel)]="incident"
            required
          /><small>Use your local date and time.</small></label
        >
        <label class="field"
          >Where did it happen?<input
            name="location"
            [(ngModel)]="location"
            required
            maxlength="300"
            placeholder="For example, Sukhumvit Road, Bangkok"
        /></label>
        <label class="field"
          >Tell us what happened<textarea
            name="description"
            [(ngModel)]="description"
            required
            maxlength="5000"
            rows="4"
            placeholder="Describe the incident and anything you would like us to know."
          ></textarea>
        </label>
        <div class="info-banner quiet">
          <ui-icon name="file" />
          <p>
            You can add photos or documents after submission. Your policy
            determines the cover; you do not need to request an amount.
          </p>
        </div>
      </div>
      <div class="dialog-footer">
        <button
          type="button"
          class="button secondary"
          (click)="dismiss()"
          [disabled]="busy()"
        >
          Cancel</button
        ><button
          class="button primary"
          type="submit"
          [disabled]="busy() || !policyId"
        >
          {{ busy() ? "Submitting…" : "Submit claim" }}<ui-icon name="arrow" />
        </button>
      </div>
    </form>
  </dialog>`,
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
    this.closed.emit();
  }
  async submit() {
    if (this.busy()) return;
    this.error.set("");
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
    this.busy.set(true);
    try {
      const result = await this.api.send<{ id: string }>(
        "/claims",
        "POST",
        body,
        undefined,
        this.key,
      );
      this.created.emit(result.id);
    } catch (e) {
      this.error.set((e as Error).message);
    } finally {
      this.busy.set(false);
    }
  }
}
