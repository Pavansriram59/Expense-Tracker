import { Component, computed, forwardRef, inject, input, model, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';
import { NavigationStart, Router } from '@angular/router';
import { filter } from 'rxjs';
import { BrnPopover, BrnPopoverContent } from '@spartan-ng/brain/popover';
import {
  BrnSelect, BrnSelectContent, BrnSelectItem, BrnSelectList, BrnSelectTrigger, BrnSelectValue,
} from '@spartan-ng/brain/select';
import { FinanceIcon } from './finance-icon';

export interface SelectOption<T extends string = string> {
  value: T;
  label: string;
}

/** Token-styled Spartan Select shared by signal filters and reactive editors. */
@Component({
  selector: 'app-select',
  imports: [BrnPopover, BrnPopoverContent, BrnSelect, BrnSelectContent, BrnSelectItem,
    BrnSelectList, BrnSelectTrigger, BrnSelectValue, FinanceIcon],
  providers: [{ provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => HlmSelect), multi: true }],
  templateUrl: './helm-select.html',
  styleUrl: './helm-select.css',
})
export class HlmSelect<T extends string> implements ControlValueAccessor {
  private static nextId = 0;
  readonly controlId = `finance-select-${++HlmSelect.nextId}`;
  readonly listId = this.controlId + '-options';
  readonly label = input.required<string>();
  readonly hideLabel = input(false);
  readonly options = input.required<readonly SelectOption<T>[]>();
  readonly placeholder = input('Choose an option');
  readonly required = input(false);
  readonly invalid = input(false);
  readonly describedBy = input<string | null>(null);
  readonly disabled = input(false);
  readonly value = model<T | null>(null);
  private readonly formDisabled = signal(false);
  readonly isDisabled = computed(() => this.disabled() || this.formDisabled());
  readonly selection = computed(() => this.options().some(option => option.value === this.value()) ? this.value() : null);
  readonly itemToString = (value: T) => this.options().find(option => option.value === value)?.label ?? '';
  readonly brain = viewChild<BrnSelect<T>>(BrnSelect);
  private readonly popover = viewChild(BrnPopover);
  private onChange?: (value: T) => void;
  private onTouched?: () => void;

  constructor() {
    inject(Router).events.pipe(filter(event => event instanceof NavigationStart), takeUntilDestroyed())
      .subscribe(() => this.popover()?.close());
  }

  /** Pass a user choice to both the signal and Angular form consumers. */
  choose(value: T | null): void {
    if (value === null) return;
    this.value.set(value);
    this.onChange?.(value);
    this.touch();
  }

  /** Mark the control touched when leaving the trigger or closing the options. */
  touch(): void { this.onTouched?.(); }

  /** Route focused listbox keys to the same Spartan manager as the trigger. */
  navigateOptions(event: KeyboardEvent, popover: BrnPopover): void {
    const select = this.brain();
    if (event.key === 'Tab') {
      popover.close();
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      const item = select?.keyManager.activeItem;
      if (item && !item.disabled) select?.select(item.value());
      else popover.close();
    } else if (event.key !== 'Escape') {
      select?.keyManager.onKeydown(event);
    }
  }

  /** Synchronize the externally managed form value. */
  writeValue(value: T | null): void { this.value.set(value); }
  /** Register the form's value callback. */
  registerOnChange(fn: (value: T) => void): void { this.onChange = fn; }
  /** Register the form's touch callback. */
  registerOnTouched(fn: () => void): void { this.onTouched = fn; }
  /** Synchronize form-driven disabled state. */
  setDisabledState(disabled: boolean): void { this.formDisabled.set(disabled); }
}
