import { Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';

import { Observable } from 'rxjs';
import { requestState } from '../core/api/request-state';
import { RequestStatus } from './request-status';

type DetailField = { label: string; value: string };

/** Read-only details surface shared by financial features. */
@Component({
  imports: [MatDialogModule, MatButtonModule, RequestStatus],
  styleUrl: './details.css', templateUrl: './details.html',
})
export class Details {
  readonly data = inject<{ title: string; fields?: DetailField[]; load?: Observable<DetailField[]> }>(MAT_DIALOG_DATA);
  readonly request = requestState<DetailField[]>();

  constructor() {
    if (this.data.load) this.request.load(this.data.load);
  }
}
