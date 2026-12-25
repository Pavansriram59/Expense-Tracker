import { Directive, effect, inject } from '@angular/core';
import { BrnTooltip, provideBrnTooltipDefaultOptions } from '@spartan-ng/brain/tooltip';

/** Spartan Helm tooltip skin adapted to the installed Brain API and TrueSpend tokens. */
@Directive({
  selector: '[hlmTooltip]',
  providers: [provideBrnTooltipDefaultOptions({
    tooltipContentClasses: 'spartan-tooltip-content',
    arrowClasses: () => 'spartan-tooltip-arrow',
    hideDelay: 0,
  })],
  hostDirectives: [{
    directive: BrnTooltip,
    inputs: ['brnTooltip: hlmTooltip', 'position', 'tooltipDisabled'],
  }],
  host: {
    '[attr.title]': 'null',
    '(click)': 'dismiss()',
    '(document:keydown.escape)': 'dismiss()',
  },
})
export class HlmTooltip {
  private readonly tooltip = inject(BrnTooltip, { self: true });

  constructor() {
    effect(() => {
      if (this.tooltip.tooltipDisabled()) this.dismiss();
    });
  }

  /** Cancel pending shows and dismiss the Brain overlay without moving focus. */
  dismiss(): void {
    // @ts-expect-error Brain alpha.707 has no public dismissal method. Its delay queue also cancels pending shows.
    this.tooltip.delay(false);
  }
}
