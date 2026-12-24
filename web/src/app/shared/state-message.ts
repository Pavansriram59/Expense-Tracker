import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { icons } from './icons';
import { Component, input } from '@angular/core';

/** Shared status, empty, loading and error presentation. */
@Component({
  imports: [FaIconComponent],
  selector: 'app-state-message',
  styleUrl: './state-message.css', templateUrl: './state-message.html',
})
export class StateMessage {
  readonly icons = icons;
  readonly kind = input<'empty' | 'loading' | 'error' | 'success'>('empty');
  readonly title = input.required<string>();
  readonly message = input('');
}
