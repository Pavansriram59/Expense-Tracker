import { Component, input } from '@angular/core';

/** Shared status, empty, loading and error presentation. */
@Component({
  selector: 'app-state-message',
  template: `<div class="state-message" [attr.role]="kind() === 'error' ? 'alert' : 'status'">
    <strong>{{ title() }}</strong>
    @if (message()) { <p>{{ message() }}</p> }
  </div>`,
})
export class StateMessage {
  readonly kind = input<'empty' | 'loading' | 'error' | 'success'>('empty');
  readonly title = input.required<string>();
  readonly message = input('');
}
