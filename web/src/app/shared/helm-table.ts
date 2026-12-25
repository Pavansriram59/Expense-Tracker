// Adapted from Spartan Helm Table; see ../core/sidebar/LICENSE.md.
import { Directive } from '@angular/core';

@Directive({ selector: 'div[hlmTableContainer]', host: { 'data-slot': 'table-container', class: 'spartan-table-container' } })
export class HlmTableContainer {}

@Directive({ selector: 'table[hlmTable]', host: { 'data-slot': 'table', class: 'spartan-table' } })
export class HlmTable {}

@Directive({ selector: 'thead[hlmTHead]', host: { 'data-slot': 'table-header', class: 'spartan-table-header' } })
export class HlmTHead {}

@Directive({ selector: 'tbody[hlmTBody]', host: { 'data-slot': 'table-body', class: 'spartan-table-body' } })
export class HlmTBody {}

@Directive({ selector: 'tr[hlmTr]', host: { 'data-slot': 'table-row', class: 'spartan-table-row' } })
export class HlmTr {}

@Directive({ selector: 'th[hlmTh]', host: { 'data-slot': 'table-head', class: 'spartan-table-head' } })
export class HlmTh {}

@Directive({ selector: 'td[hlmTd]', host: { 'data-slot': 'table-cell', class: 'spartan-table-cell' } })
export class HlmTd {}

export const HlmTableImports = [HlmTableContainer, HlmTable, HlmTHead, HlmTBody, HlmTr, HlmTh, HlmTd] as const;
