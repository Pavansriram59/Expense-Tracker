// Adapted from Spartan Helm Card; see ../core/sidebar/LICENSE.md.
import { Directive } from '@angular/core';

/** Root slot for a token-styled Spartan card. */
@Directive({ selector: '[hlmCard],hlm-card', host: { 'data-slot': 'card' } })
export class HlmCard {}

/** Header slot for the card's identity and optional action. */
@Directive({ selector: '[hlmCardHeader],hlm-card-header', host: { 'data-slot': 'card-header' } })
export class HlmCardHeader {}

/** Title slot that preserves the native heading level. */
@Directive({ selector: '[hlmCardTitle]', host: { 'data-slot': 'card-title' } })
export class HlmCardTitle {}

/** Description slot for secondary card information. */
@Directive({ selector: '[hlmCardDescription]', host: { 'data-slot': 'card-description' } })
export class HlmCardDescription {}

/** Slot for a header action such as a contextual menu. */
@Directive({ selector: '[hlmCardAction]', host: { 'data-slot': 'card-action' } })
export class HlmCardAction {}

/** Body slot for the card's primary information. */
@Directive({ selector: '[hlmCardContent]', host: { 'data-slot': 'card-content' } })
export class HlmCardContent {}

export const HlmCardImports = [HlmCard, HlmCardHeader, HlmCardTitle, HlmCardDescription, HlmCardAction, HlmCardContent] as const;
