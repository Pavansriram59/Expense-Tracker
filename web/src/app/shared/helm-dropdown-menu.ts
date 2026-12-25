// Adapted from Spartan Helm Dropdown Menu; see ../core/sidebar/LICENSE.md.
import { CdkMenu, CdkMenuItem, CdkMenuTrigger } from '@angular/cdk/menu';
import { Directive, inject } from '@angular/core';
import { createMenuPosition } from '@spartan-ng/brain/core';

/** End-aligned Helm trigger with Spartan's viewport fallback positions and CDK dismissal. */
@Directive({
  selector: '[hlmDropdownMenuTrigger]',
  hostDirectives: [{ directive: CdkMenuTrigger, inputs: ['cdkMenuTriggerFor: hlmDropdownMenuTrigger'] }],
  host: { 'data-slot': 'dropdown-menu-trigger' },
})
export class HlmDropdownMenuTrigger {
  constructor() {
    inject(CdkMenuTrigger, { self: true }).menuPosition = createMenuPosition('end', 'bottom');
  }
}

/** Helm menu surface rendered in the CDK overlay container. */
@Directive({
  selector: 'hlm-dropdown-menu',
  hostDirectives: [CdkMenu],
  host: { class: 'spartan-dropdown-menu', 'data-slot': 'dropdown-menu' },
})
export class HlmDropdownMenu {}

/** Menu item that uses CDK's keyboard, disabled and selection handling. */
@Directive({
  selector: 'button[hlmDropdownMenuItem]',
  hostDirectives: [{ directive: CdkMenuItem, inputs: ['cdkMenuItemDisabled: disabled'], outputs: ['cdkMenuItemTriggered: triggered'] }],
  host: { class: 'spartan-dropdown-menu-item', 'data-slot': 'dropdown-menu-item' },
})
export class HlmDropdownMenuItem {}

export const HlmDropdownMenuImports = [HlmDropdownMenuTrigger, HlmDropdownMenu, HlmDropdownMenuItem] as const;
