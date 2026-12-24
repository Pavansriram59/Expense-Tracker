import { Component } from '@angular/core';
import { BrnDialogClose, BrnDialogService, BrnDialogTitle, injectBrnDialogContext } from '@spartan-ng/brain/dialog';

import { Observable } from 'rxjs';
import { requestState } from '../core/api/request-state';
import { RequestStatus } from './request-status';
import { HlmButton } from './helm-controls';

type DetailField = { label: string; value: string };
type DetailsData = { title: string; fields?: DetailField[]; load?: Observable<DetailField[]> };

/** Read-only details surface shared by financial features. */
@Component({
  imports: [BrnDialogClose, BrnDialogTitle, HlmButton, RequestStatus],
  styleUrl: './details.css', templateUrl: './details.html',
})
export class Details {
  readonly data = injectBrnDialogContext<DetailsData>();
  readonly request = requestState<DetailField[]>();

  constructor() {
    if (this.data.load) this.request.load(this.data.load);
  }
}

/** Present read-only finance data in the shared modal surface. */
export function openDetails(dialog: BrnDialogService, data: DetailsData, width?: '420' | '460'): void {
  dialog.open(Details, undefined, data, {
    panelClass: width ? ['finance-dialog', 'finance-dialog-' + width] : 'finance-dialog',
    backdropClass: 'finance-scrim',
    closeOnOutsidePointerEvents: false,
  });
}
