import { HttpErrorResponse } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { EMPTY, catchError, firstValueFrom } from 'rxjs';
import { GmailApi, GmailStatus } from '../../core/api/gmail-api';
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
  imports: [DatePipe, RouterLink, MatButtonModule, RequestStatus, StateMessage],
  templateUrl: './connected-accounts.html',
})
export class ConnectedAccounts {
  private readonly api = inject(GmailApi);
  private readonly dialog = inject(MatDialog);
  private readonly snack = inject(MatSnackBar);
  readonly sandbox = inject(GmailDemo);
  readonly demo = inject(FinanceStore).demo || inject(ActivatedRoute).snapshot.data['synthetic'] === true;
  readonly request = requestState<GmailStatus>();
  private readonly current = signal<GmailStatus | null>(null);
  readonly connection = computed(() => this.current() ?? this.request.value());
  readonly statusText = computed(() => this.demo ? (this.sandbox.connected() ? 'Connected' : 'Not connected')
    : this.unavailable() ? 'Unavailable' : this.connection() ? statuses[this.connection()!.status] : 'Not loaded');
  readonly unavailable = signal(false);
  readonly busy = signal(false);
  readonly message = signal('');
  readonly error = signal('');
  readonly lastSync = computed(() => this.sandbox.imports().find(entry => entry.status !== 'Failed')?.at);
  readonly reviewRoute = this.demo ? '/transactions/review/demo' : '/transactions/review';

  constructor() {
    const callback = inject(GMAIL_RETURN)();
    if (this.demo) return;
    if (callback.kind === 'authorized') {
      void this.perform(async () => {
        this.current.set(await firstValueFrom(this.api.complete(callback.flowId, callback.result)));
        this.message.set('Gmail connected.');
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

  /** Request import; report the backend's known Phase 7 contract gap accurately. */
  async sync(simulateFailure = false): Promise<void> {
    if (this.demo) {
      const entry = this.sandbox.sync(simulateFailure);
      this.error.set(entry.error ?? '');
      this.message.set(entry.error ? '' : entry.imported ? 'Synthetic import complete.' : 'No new transactions.');
      return;
    }
    await this.perform(async () => {
      await firstValueFrom(this.api.sync().pipe(catchError(error => {
        if (!isCode(error, 'GMAIL_SYNC_NOT_IMPLEMENTED')) throw error;
        this.message.set('The connection was checked. The server cannot read or import emails yet.');
        return EMPTY;
      })), { defaultValue: undefined });
      this.load();
    }, true);
  }

  private async perform(task: () => Promise<void>, reloadOnError = false): Promise<void> {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    try { await task(); }
    catch (error) {
      this.error.set(apiError(error));
      if (reloadOnError) this.load();
    } finally { this.busy.set(false); }
  }
}
