import {
  Component,
  EventEmitter,
  Output,
  OnInit,
  OnDestroy,
  HostListener,
  inject,
  signal,
} from "@angular/core";
import { CommonModule } from "@angular/common";
import { ApiService } from "./api.service";
import { IconComponent } from "./icon.component";
import { Page } from "./models";
import { Subscription } from "rxjs";
import { LatestRequest } from "./latest-request.mjs";
import { destination } from "./checklist-model.mjs";
interface ReplyNotification {
  id: string;
  source: string;
  kind: string;
  claimId: string;
  requirementId?: string;
  reference: string;
  createdAt: string;
}
@Component({
  selector: "claim-notifications",
  standalone: true,
  imports: [CommonModule, IconComponent],
  template: `
    <button
      class="notification-button icon-button"
      [attr.aria-label]="'Updates: ' + total() + ' unread'"
      [attr.aria-expanded]="expanded()"
      aria-controls="updates-panel"
      (click)="expanded.set(!expanded()); refresh()"
    >
      <ui-icon name="bell" />
      @if (total()) {
        <span class="unread-badge">{{ total() > 99 ? "99+" : total() }}</span>
      }
      @if (error()) {
        <span class="notification-error-dot">!</span>
      }
    </button>
    @if (expanded()) {
      <section
        id="updates-panel"
        class="notification-panel"
        aria-label="Claim updates"
      >
        <div class="panel-title-row">
          <h2>
            Updates <span class="count-badge">{{ total() }} unread</span>
          </h2>
          <button
            class="icon-button"
            aria-label="Close updates"
            (click)="expanded.set(false)"
          >
            <ui-icon name="close" />
          </button>
        </div>
        <p class="notification-caption">
          Claim updates are checked every 15 seconds.
        </p>
        @if (error()) {
          <p class="file-error" role="alert">
            {{ error() }}
            <button class="text-button" (click)="refresh()">Retry</button>
          </p>
        }
        <div class="notification-list">
          @for (n of items(); track n.source + n.id) {
            <article>
              <span class="notification-dot"></span>
              <div>
                <strong>{{ label(n) }}</strong>
                <p>
                  {{ n.reference }} · {{ n.createdAt | date: "dd MMM, HH:mm" }}
                </p>
                <button
                  class="text-button"
                  (click)="view(n)"
                  [disabled]="reading()"
                >
                  View claim<ui-icon name="right" />
                </button>
              </div>
            </article>
          } @empty {
            <div class="empty-state compact">
              <ui-icon name="check" />
              <h3>
                {{
                  loading() ? "Checking for updates…" : "You’re all caught up"
                }}
              </h3>
              <p>Messages and document updates will appear here.</p>
            </div>
          }
        </div>
        @if (total() > items().length) {
          <p class="notification-caption">
            Showing the latest {{ items().length }} unread updates. Older
            updates appear as you read these.
          </p>
        }
      </section>
    }
    @if (popup(); as n) {
      <aside class="reply-popup" role="status">
        <span class="notification-dot"></span>
        <div>
          <strong>{{ label(n) }}</strong>
          <p>{{ n.reference }}</p>
          <button class="text-button" (click)="view(n)" [disabled]="reading()">
            View claim<ui-icon name="arrow" />
          </button>
        </div>
        <button
          class="icon-button"
          aria-label="Dismiss reply popup"
          (click)="popup.set(null)"
        >
          <ui-icon name="close" />
        </button>
      </aside>
    }
  `,
})
export class NotificationsComponent implements OnInit, OnDestroy {
  @Output() openClaim = new EventEmitter<{
    id: string;
    tab: string;
    requirementId?: string;
  }>();
  private gate = new LatestRequest();
  private subscription?: Subscription;
  private api = inject(ApiService);
  private timer?: ReturnType<typeof setInterval>;
  private alive = true;
  private initialized = false;
  private newest = "";
  private seen = new Set<string>();
  items = signal<ReplyNotification[]>([]);
  total = signal(0);
  expanded = signal(false);
  popup = signal<ReplyNotification | null>(null);
  error = signal("");
  loading = signal(false);
  reading = signal(false);
  ngOnInit() {
    this.subscription = this.api.notificationsChanged.subscribe(
      () => void this.refresh(true),
    );
    void this.refresh();
    this.timer = setInterval(() => {
      if (!document.hidden) void this.refresh();
    }, 15000);
  }
  ngOnDestroy() {
    this.subscription?.unsubscribe();
    this.alive = false;
    clearInterval(this.timer);
  }
  @HostListener("document:keydown.escape") escape() {
    this.expanded.set(false);
    this.popup.set(null);
  }
  label(n: ReplyNotification) {
    const documents: Record<string, string> = {
      DOCUMENT_REJECTED: "Document replacement needed",
      DOCUMENT_ACCEPTED: "Document accepted",
      DOCUMENT_UPLOADED: "Document ready for review",
      DOCUMENT_WAIVED: "Document requirement waived",
      DOCUMENT_WAIVER_CLEARED: "Document waiver cleared",
    };
    return (
      documents[n.kind] ||
      (n.kind === "REQUEST_INFORMATION"
        ? "More information requested"
        : n.kind === "RESPOND"
          ? "New information response"
          : "New message on your claim")
    );
  }
  async refresh(force = false) {
    if (this.loading() && !force) return;
    this.loading.set(true);
    try {
      const result = await this.gate.run(() =>
        this.api.get<Page<ReplyNotification>>("/notifications?size=20"),
      );
      if (!this.alive || !result) return;
      const incoming = result.items.find(
        (n: ReplyNotification) =>
          !this.seen.has(n.source + n.id) && n.createdAt >= this.newest,
      );
      if (this.initialized && incoming) this.popup.set(incoming);
      for (const n of result.items) {
        this.seen.add(n.source + n.id);
        if (n.createdAt > this.newest) this.newest = n.createdAt;
      }
      if (
        this.popup() &&
        !result.items.some((n: ReplyNotification) => n.id === this.popup()?.id)
      )
        this.popup.set(null);
      this.initialized = true;
      this.items.set(result.items);
      this.total.set(result.totalElements);
      this.error.set("");
    } catch (e) {
      if (this.alive) this.error.set("Updates could not be refreshed.");
    } finally {
      this.loading.set(false);
    }
  }
  async view(n: ReplyNotification) {
    if (this.reading()) return;
    this.reading.set(true);
    try {
      if (!n.kind.startsWith("DOCUMENT_"))
        await this.api.send(
          "/notifications/" + n.source + "/" + n.id + "/read",
          "POST",
        );
      if (!this.alive) return;
      this.popup.set(null);
      this.expanded.set(false);
      this.openClaim.emit(destination(n));
      await this.refresh(true);
    } catch (e) {
      if (this.alive) {
        this.error.set((e as Error).message);
        this.expanded.set(true);
      }
    } finally {
      this.reading.set(false);
    }
  }
}
