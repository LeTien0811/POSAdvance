import { Injectable, signal } from '@angular/core';
import { Subject } from 'rxjs';
@Injectable({providedIn: 'root'})
export class WorkspaceRequestContext {
  readonly merchantId = signal<string | null>(null);
  readonly changed = new Subject<void>();
  invalidateRequests(): void { this.changed.next(); }
  selectMerchant(id: string | null): void {
    if (this.merchantId() === id) return;
    this.invalidateRequests();
    this.merchantId.set(id);
  }
}
