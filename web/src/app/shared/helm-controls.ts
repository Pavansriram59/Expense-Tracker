import { Directive } from '@angular/core';
import { BrnButton } from '@spartan-ng/brain/button';
import { BrnInput } from '@spartan-ng/brain/input';

/** TrueSpend's Helm skin for native buttons and action links. */
@Directive({
  selector: 'button[hlmButton], a[hlmButton]',
  hostDirectives: [{ directive: BrnButton, inputs: ['disabled'] }],
  host: { class: 'hlm-button' },
})
export class HlmButton {}

/** TrueSpend's Helm skin for native text, search and date inputs. */
@Directive({
  selector: 'input[hlmInput]',
  hostDirectives: [{ directive: BrnInput, inputs: ['id'] }],
  host: { class: 'hlm-input' },
})
export class HlmInput {}
