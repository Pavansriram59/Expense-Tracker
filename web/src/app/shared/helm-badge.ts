// Adapted from Spartan Helm Badge; see ../core/sidebar/LICENSE.md.
import { Directive, input } from '@angular/core';

/** Token-styled Helm badge variants used for provenance and review status. */
@Directive({
  selector: '[hlmBadge]',
  host: { class: 'spartan-badge', 'data-slot': 'badge', '[attr.data-variant]': 'variant()' },
})
export class HlmBadge {
  readonly variant = input<'secondary' | 'outline' | 'warning'>('secondary');
}
