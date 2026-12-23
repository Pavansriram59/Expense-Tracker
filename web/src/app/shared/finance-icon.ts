import { Component, computed, input } from '@angular/core';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { icons } from './icons';

/** A decorative icon selected from the finance icon vocabulary. Keep the parent text label. */
@Component({
  selector: 'app-finance-icon',
  imports: [FaIconComponent],
  templateUrl: './finance-icon.html',
  styleUrl: './finance-icon.css',
  host: { 'aria-hidden': 'true' },
})
export class FinanceIcon {
  readonly name = input.required<keyof typeof icons>();
  readonly glyph = computed(() => icons[this.name()]);
}
