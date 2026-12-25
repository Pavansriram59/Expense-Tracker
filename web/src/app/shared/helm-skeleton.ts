// Adapted from Spartan Helm Skeleton; see ../core/sidebar/LICENSE.md.
import { Directive } from '@angular/core';

/** Decorative Spartan loading placeholder; the parent announces loading once. */
@Directive({
  selector: '[hlmSkeleton],hlm-skeleton',
  host: { 'data-slot': 'skeleton', 'aria-hidden': 'true', class: 'block motion-safe:animate-pulse' },
})
export class HlmSkeleton {}
