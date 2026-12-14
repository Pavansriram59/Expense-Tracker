import { Component, inject } from '@angular/core';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatButtonModule } from '@angular/material/button';

/** Read-only details surface shared by financial features. */
@Component({
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content>
      <dl class="details">
        @for (field of data.fields; track field.label) {
          <div><dt>{{ field.label }}</dt><dd>{{ field.value }}</dd></div>
        }
      </dl>
    </mat-dialog-content>
    <mat-dialog-actions align="end"><button mat-button mat-dialog-close>Close</button></mat-dialog-actions>
  `,
})
export class Details {
  readonly data = inject<{ title: string; fields: { label: string; value: string }[] }>(MAT_DIALOG_DATA);
}
