import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map } from 'rxjs';
import { apiRoot } from './config';

const endpoint = apiRoot + '/email-connections/gmail';
export interface GmailStatus {
  provider: 'gmail';
  status: 'disconnected' | 'connected' | 'reauthorization_required' | 'revocation_pending';
  scopes: string[];
}
export interface GmailAuthorization { flow_id: string; authorization_url: string; expires_at: string }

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

  /** Ask the backend to validate the connection and start an import if supported. */
  sync() { return this.http.post<void>(endpoint + '/sync', null); }
}
