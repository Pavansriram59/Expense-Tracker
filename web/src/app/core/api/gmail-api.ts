import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map } from 'rxjs';
import { apiRoot } from './config';

const endpoint = apiRoot + '/email-connections/gmail';
export interface GmailStatus {
  provider: 'gmail';
  status: 'disconnected' | 'connected' | 'reauthorization_required' | 'revocation_pending';
  scopes: string[];
  last_successful_sync_at?: string | null;
}
export interface GmailAuthorization { flow_id: string; authorization_url: string; expires_at: string }
export interface GmailImportRequest { batch_id: string; date_from?: string; date_to?: string; mode?: 'historical' | 'incremental' }
export interface GmailBatch {
  batch_id: string; date_from: string; date_to: string; created_at: string; updated_at: string;
  status: 'running' | 'retry_wait' | 'reauthorization_required' | 'completed' | 'completed_with_errors' | 'failed';
  staged: number; duplicates: number; skipped: number; failed: number;
  error_code: string | null; retry_at: string | null;
  mode: 'historical' | 'incremental';
  stage: 'historical' | 'bootstrap' | 'recovery' | 'history';
  pages_processed: number;
  coverage_gap: boolean;
}

/** The API never receives provider tokens from Angular or exposes them to it. */
@Injectable({ providedIn: 'root' })
export class GmailApi {
  private readonly http = inject(HttpClient);

  /** Read the backend's shared connection status. */
  status() { return this.http.get<GmailStatus>(endpoint + '/status'); }

  /** Create an Angular authorization attempt for the signed-in app session. */
  authorize() { return this.http.post<GmailAuthorization>(endpoint + '/authorize', { platform: 'angular' }); }

  /** Exchange the opaque callback result on the backend. */
  complete(flow_id: string, result: string) {
    return this.http.post<GmailStatus>(endpoint + '/complete', { flow_id, result });
  }

  /** Disconnect immediately; a 202 response keeps revocation retry available. */
  disconnect() {
    return this.http.delete<GmailStatus>(endpoint + '/disconnect', { observe: 'response' }).pipe(
      map(response => response.body ?? { provider: 'gmail', status: 'disconnected', scopes: [] } satisfies GmailStatus),
    );
  }

  /** Start a historical or incremental import, or resume a durable batch ID. */
  sync(request?: GmailImportRequest) { return this.http.post<GmailBatch>(endpoint + '/sync', request ?? null); }

  /** Read recent owner-private import results without contacting Google. */
  imports() { return this.http.get<GmailBatch[]>(endpoint + '/sync'); }

  /** Read a durable checkpoint after a caller loses an import response. */
  batch(id: string) { return this.http.get<GmailBatch>(endpoint + '/sync/' + id); }
}
