import { Injectable } from "@angular/core";
import { Actor } from "./models";
import { Subject } from "rxjs";
export class ApiError extends Error {
  constructor(
    message: string,
    public status: number,
  ) {
    super(message);
  }
}
@Injectable({ providedIn: "root" })
export class ApiService {
  readonly notificationsChanged = new Subject<void>();
  private token = "";
  private header = "X-XSRF-TOKEN";
  async refreshCsrf() {
    const csrf = await this.get<{ token: string; headerName: string }>(
      "/auth/csrf",
    );
    this.token = csrf.token;
    this.header = csrf.headerName;
  }
  async login(username: string): Promise<Actor> {
    await this.refreshCsrf();
    try {
      await this.send("/auth/logout", "POST");
    } catch (error) {
      if (!(error instanceof ApiError) || ![401, 403].includes(error.status))
        throw error;
    }
    await this.refreshCsrf();
    await this.request("/auth/login", {
      method: "POST",
      headers: {
        "Content-Type": "application/x-www-form-urlencoded",
        [this.header]: this.token,
      },
      body: new URLSearchParams({ username, password: "DemoPass123!" }),
    });
    await this.refreshCsrf();
    return this.get<Actor>("/me");
  }
  get<T>(path: string): Promise<T> {
    return this.request<T>(path);
  }
  send<T>(
    path: string,
    method: string,
    body?: unknown,
    version?: number,
    key?: string,
  ): Promise<T> {
    const headers: Record<string, string> = { [this.header]: this.token };
    if (version !== undefined) headers["If-Match"] = `"${version}"`;
    if (key) headers["Idempotency-Key"] = key;
    if (body !== undefined) headers["Content-Type"] = "application/json";
    return this.request<T>(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  }
  upload(
    claimId: string,
    file: File,
    requirementId: string,
    version: number,
    key: string,
    replacesAttachmentId?: string,
  ) {
    const data = new FormData();
    data.append("file", file);
    data.append("requirementId", requirementId);
    if (replacesAttachmentId)
      data.append("replacesAttachmentId", replacesAttachmentId);
    return this.request<{ claimVersion: number }>(
      `/claims/${claimId}/attachments`,
      {
        method: "POST",
        headers: {
          [this.header]: this.token,
          "If-Match": `"${version}"`,
          "Idempotency-Key": key,
        },
        body: data,
      },
    );
  }
  private async request<T>(
    path: string,
    options: RequestInit = {},
  ): Promise<T> {
    let response: Response;
    try {
      response = await fetch("/api/v1" + path, {
        ...options,
        credentials: "same-origin",
      });
    } catch {
      throw new ApiError(
        "Cannot reach the server. Please check your connection and try again.",
        0,
      );
    }
    if (!response.ok) {
      const problem = await response.json().catch(() => ({}));
      throw new ApiError(
        response.status === 412
          ? "This claim has changed. Refresh it and review the latest details before trying again."
          : problem.detail ||
              `Request could not be completed (${response.status}).`,
        response.status,
      );
    }
    return response.status === 204 ? (undefined as T) : response.json();
  }
}
