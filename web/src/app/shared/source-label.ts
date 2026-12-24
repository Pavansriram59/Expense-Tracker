import { Component, computed, input } from '@angular/core';
import { FinanceIcon } from './finance-icon';

/** Identifies transaction provenance without replacing the source text. */
@Component({
  selector: 'app-source-label',
  imports: [FinanceIcon],
  templateUrl: './source-label.html',
  styleUrl: './source-label.css',
})
export class SourceLabel {
  readonly source = input.required<string>();
  readonly icon = computed(() => {
    switch (this.source().toLowerCase()) {
      case 'gmail': return 'gmail';
      case 'sms': return 'sms';
      default: return 'manual';
    }
  });
}
