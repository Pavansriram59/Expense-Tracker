import { Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { StateMessage } from './state-message';

/** Shared feedback for loading and retryable API reads. */
@Component({
  selector: 'app-request-status',
  imports: [StateMessage, MatButtonModule],
  template: `
    @if (loading()) { <app-state-message kind="loading" title="Loading…" /> }
    @if (error()) {
      <div class="panel text-center">
        <app-state-message kind="error" [title]="error()" />
        <button mat-stroked-button (click)="retry.emit()">Retry</button>
      </div>
    }
  `,
})
export class RequestStatus {
  readonly loading = input(false);
  readonly error = input('');
  readonly retry = output<void>();
}
