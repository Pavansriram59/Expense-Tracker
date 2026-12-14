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
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <app-request-status [loading]="request.loading()" [error]="request.error()" (retry)="request.retry()" />
      <dl class="details">
        @for (field of request.value() ?? data.fields ?? []; track field.label) {
          <div><dt>{{ field.label }}</dt><dd>{{ field.value }}</dd></div>
        }
      </dl>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-button mat-dialog-close>Close</button></mat-dialog-actions>
  `,
})
export class Details {
  readonly data = inject<{ title: string; fields?: DetailField[]; load?: Observable<DetailField[]> }>(MAT_DIALOG_DATA);
  readonly request = requestState<DetailField[]>();

  constructor() {
    if (this.data.load) this.request.load(this.data.load);
  }
}
