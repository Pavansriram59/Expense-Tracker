import { Component, computed, input } from '@angular/core';

/** Draws a bounded progress indicator while leaving the exact percentage visible in text. */
@Component({
  selector: 'app-finance-progress',
  templateUrl: './finance-progress.html',
  styleUrl: './finance-progress.css',
})
export class FinanceProgress {
  readonly label = input.required<string>();
  readonly percent = input.required<string>();
  readonly radial = input(false);
  readonly warning = input(false);
  readonly bounded = computed(() => {
    const value = Number(this.percent());
    return Number.isFinite(value) ? Math.max(0, Math.min(100, value)) : 0;
  });
}
