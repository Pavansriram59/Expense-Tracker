import { Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { StateMessage } from './state-message';

/** Shared feedback for loading and retryable API reads. */
@Component({
  selector: 'app-request-status',
  imports: [StateMessage, MatButtonModule],
  styleUrl: './request-status.css', templateUrl: './request-status.html',
})
export class RequestStatus {
  readonly loading = input(false);
  readonly error = input('');
  readonly retry = output<void>();
}
