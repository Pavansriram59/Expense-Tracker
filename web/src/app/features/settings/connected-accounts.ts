import { FinanceIcon } from '../../shared/finance-icon';
import { BrnButton } from '@spartan-ng/brain/button';
import { BrnInput } from '@spartan-ng/brain/input';
import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { catchError, firstValueFrom, timer } from 'rxjs';
import { GmailApi, GmailBatch, GmailImportRequest, GmailStatus } from '../../core/api/gmail-api';
import { GMAIL_RETURN, googleConsentUrl, rememberGmailFlow } from '../../core/api/gmail-return';
import { apiError, requestState } from '../../core/api/request-state';
import { GmailDemo } from '../../mocks/gmail-demo';
import { openEditor } from '../../shared/editor';
import { RequestStatus } from '../../shared/request-status';
import { StateMessage } from '../../shared/state-message';
import { FinanceStore } from '../../state/finance-store';

const statuses = {
  disconnected: 'Not connected', connected: 'Connected',
  reauthorization_required: 'Reconnect required', revocation_pending: 'Revocation pending',
} as const;

function isCode(error: unknown, code: string): boolean {
  return error instanceof HttpErrorResponse && error.error?.code === code;
}

/** Shared Gmail state and deliberately isolated synthetic import history. */
@Component({
  imports: [FinanceIcon, BrnButton, BrnInput, DatePipe, RouterLink, MatButtonModule, RequestStatus, StateMessage],
  styleUrl: './connected-accounts.css', templateUrl: './connected-accounts.html',
})
export class ConnectedAccounts {
  private readonly api = inject(GmailApi);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  private readonly destroyRef = inject(DestroyRef);
  readonly sandbox = inject(GmailDemo);
  readonly demo = inject(FinanceStore).demo || inject(ActivatedRoute).snapshot.data['synthetic'] === true;
  readonly request = requestState<GmailStatus>();
  readonly history = requestState<GmailBatch[]>();
  readonly progress = signal<GmailBatch | null>(null);
  readonly dateFrom = signal('');
  readonly dateTo = signal('');
  readonly activeImport = signal<GmailImportRequest | undefined>(undefined);
  private readonly current = signal<GmailStatus | null>(null);
  readonly connection = computed(() => this.current() ?? this.request.value());
  readonly statusText = computed(() => this.demo ? (this.sandbox.connected() ? 'Connected' : 'Not connected')
    : this.unavailable() ? 'Unavailable' : this.connection() ? statuses[this.connection()!.status] : 'Not loaded');
  readonly unavailable = signal(false);
  readonly busy = signal(false);
  readonly message = signal('');
  readonly error = signal('');
  readonly lastSync = computed(() => this.demo
    ? this.sandbox.imports().find(entry => entry.status !== 'Failed')?.at
    : this.connection()?.last_successful_sync_at);
  readonly stageLabels: Record<GmailBatch['stage'], string> = {
    historical: 'Historical import', bootstrap: 'Initial mailbox scan',
    recovery: 'Recovery scan', history: 'New messages',
  };
  readonly batchLabels: Record<GmailBatch['status'], string> = {
    running: 'In progress', retry_wait: 'Waiting to retry', reauthorization_required: 'Reconnect required',
    completed: 'Complete', completed_with_errors: 'Complete with skipped failures', failed: 'Failed',
  };
  readonly reviewRoute = this.demo ? '/transactions/review/demo' : '/transactions/review';

  constructor() {
    const callback = inject(GMAIL_RETURN)();
    if (this.demo) return;
    this.loadHistory();
    if (callback.kind === 'authorized') {
      void this.perform(async () => {
        this.current.set(await firstValueFrom(this.api.complete(callback.flowId, callback.result)));
        this.message.set('Gmail connected.');
        this.load();
      }, true);
    } else {
      const notices = {
        none: '', invalid: 'This authorization attempt is invalid or expired. Start again.',
        denied: 'Google authorization was cancelled. No new access was granted.',
        provider_error: 'Google could not complete authorization. Try connecting again.',
      };
      this.message.set(notices[callback.kind]);
      this.load();
    }
  }

  /** Read current backend status without treating disabled Gmail as disconnected. */
  load(): void {
    this.current.set(null);
    this.unavailable.set(false);
    this.request.load(this.api.status().pipe(catchError(error => {
      if (isCode(error, 'GMAIL_DISABLED')) {
        this.unavailable.set(true);
      }
      throw error;
    })), true);
  }

  /** Begin a same-tab browser authorization or explicitly connect the demo mailbox. */
  async connect(): Promise<void> {
    if (this.demo) { this.sandbox.connected.set(true); return; }
    await this.perform(async () => {
      const attempt = await firstValueFrom(this.api.authorize());
      const destination = googleConsentUrl(attempt.authorization_url);
      rememberGmailFlow(attempt.flow_id, attempt.expires_at, sessionStorage);
      location.assign(destination.href);
    });
  }

  /** Ask for confirmation because disconnection stops future access. */
  disconnect(): void {
    if (this.busy()) return;
    openEditor(this.dialog, this.snack, {
      title: 'Disconnect Gmail?', fields: [], action: 'Disconnect',
      message: 'This stops mailbox access. Transactions already posted remain in your ledger.',
      save: async () => {
        if (this.demo) { this.sandbox.connected.set(false); return; }
        this.current.set(await firstValueFrom(this.api.disconnect()));
        this.error.set('');
        this.message.set(this.current()?.status === 'revocation_pending'
          ? 'Access is disabled. Retry revocation to finish disconnecting from Google.' : 'Gmail disconnected.');
      },
    });
  }

  /** Start a live import or retry the exact in-flight request after a network error. */
  async sync(simulateFailure = false): Promise<void> {
    if (this.demo) {
      const entry = this.sandbox.sync(simulateFailure);
      this.error.set(entry.error ?? '');
      this.message.set(entry.error ? '' : entry.imported ? 'Synthetic import complete.' : 'No new transactions.');
      return;
    }
    if (this.busy()) return;
    const date_from = this.dateFrom(), date_to = this.dateTo();
    if (!this.activeImport() && (!!date_from !== !!date_to || (date_from && date_from >= date_to))) {
      this.error.set('Choose both dates, with the end date after the start date.');
      return;
    }
    const request = this.activeImport() ?? { batch_id: crypto.randomUUID(),
      ...(date_from && date_to ? { date_from, date_to } : {}) };
    await this.advance(request);
  }

  /** Check new Gmail deliveries without changing the selected historical dates. */
  async syncNew(): Promise<void> {
    if (this.busy() || this.demo || this.activeImport()) return;
    await this.advance({ batch_id: crypto.randomUUID(), mode: 'incremental' });
  }

  /** Resume persisted progress, or restart a terminal failure in the original mode. */
  async resume(batch: GmailBatch): Promise<void> {
    if (this.busy()) return;
    if (batch.status === 'failed') {
      await this.advance(batch.mode === 'incremental'
        ? { batch_id: crypto.randomUUID(), mode: 'incremental' }
        : { batch_id: crypto.randomUUID(), date_from: batch.date_from, date_to: batch.date_to });
    } else {
      await this.advance({ batch_id: batch.batch_id });
    }
  }

  /** Reload only owner-scoped history. */
  loadHistory(): void {
    this.history.load(this.api.imports(), true);
  }

  private async advance(request: GmailImportRequest): Promise<void> {
    this.activeImport.set(request);
    await this.perform(async () => {
      let batch: GmailBatch;
      do {
        batch = await firstValueFrom(this.api.sync(request).pipe(takeUntilDestroyed(this.destroyRef)));
        this.progress.set(batch);
        request = { batch_id: batch.batch_id };
        this.activeImport.set(request);
        if (batch.status === 'running') {
          // The backend permits 20 slices per minute; avoid a browser polling burst.
          await firstValueFrom(timer(3200).pipe(takeUntilDestroyed(this.destroyRef)));
        }
      } while (batch.status === 'running' && !this.destroyRef.destroyed);
      this.activeImport.set(undefined);
      if (batch.status === 'completed' || batch.status === 'completed_with_errors') {
        this.message.set('Import complete. Review the pending transactions.');
      }
      this.load();
      this.loadHistory();
    });
  }

  private async perform(task: () => Promise<void>, reloadOnError = false): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try { await task(); }
    catch (error) {
      if (this.destroyRef.destroyed) return;
      if (isCode(error, 'GMAIL_IMPORT_DISABLED')) {
        this.activeImport.set(undefined);
        this.error.set('Gmail import is not enabled on this server.');
      } else {
        if (error instanceof HttpErrorResponse && [409, 422].includes(error.status)) this.activeImport.set(undefined);
        this.error.set(apiError(error));
      }
      if (reloadOnError || isCode(error, 'PROVIDER_REAUTH_REQUIRED')) this.load();
    } finally { this.busy.set(false); }
  }
}
