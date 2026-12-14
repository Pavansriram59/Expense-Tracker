import { InjectionToken } from '@angular/core';

const markerKey = 'canopy-gmail-flow';
const gmailPath = '/settings/gmail';
const flowPattern = /^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i;
type Callback =
  | { kind: 'none' | 'invalid' | 'denied' | 'provider_error' }
  | { kind: 'authorized'; flowId: string; result: string };

export const GMAIL_RETURN = new InjectionToken<() => Callback>('Gmail callback', {
  providedIn: 'root', factory: () => () => ({ kind: 'none' }),
});

/** Validate the external redirect; the backend supplies the PKCE parameters. */
export function googleConsentUrl(value: string): URL {
  const url = new URL(value);
  if (url.origin !== 'https://accounts.google.com' || url.username || url.password ||
      url.pathname !== '/o/oauth2/v2/auth') {
    throw new Error('The authorization address was not recognized.');
  }
  return url;
}

/** Retain only a nonsecret attempt identifier and expiry across navigation. */
export function rememberGmailFlow(flowId: string, expiresAt: string, storage: Storage): void {
  const deadline = Date.parse(expiresAt);
  if (!flowPattern.test(flowId) || !Number.isFinite(deadline) || deadline <= Date.now()) {
    throw new Error('This authorization attempt has expired. Start again.');
  }
  storage.setItem(markerKey, JSON.stringify({ flowId, deadline }));
}

/** Consume a matching, unexpired attempt; never persist the opaque callback result. */
export function parseGmailReturn(fragment: string, storage: Storage, now = Date.now()): Callback {
  const params = new URLSearchParams(fragment);
  const flowId = params.get('flow_id');
  const status = params.get('status');
  const result = params.get('result');
  try {
    const marker = JSON.parse(storage.getItem(markerKey) ?? 'null') as { flowId: string; deadline: number } | null;
    if (!flowId || marker?.flowId !== flowId || !flowPattern.test(flowId)) return { kind: 'invalid' };
    storage.removeItem(markerKey);
    if (!(marker.deadline > now) || params.getAll('flow_id').length !== 1 || params.getAll('status').length !== 1) {
      return { kind: 'invalid' };
    }
    if (status === 'denied' || status === 'provider_error') return { kind: status };
    if (status === 'authorized' && result && /^[A-Za-z0-9_-]{43}$/.test(result) && params.getAll('result').length === 1) {
      return { kind: 'authorized', flowId, result };
    }
  } catch {
    return { kind: 'invalid' };
  }
  return { kind: 'invalid' };
}

/** Scrub the fragment before routing and session restoration. */
export function captureGmailReturn(): Callback {
  if (location.pathname !== gmailPath || !location.hash) return { kind: 'none' };
  const fragment = location.hash.slice(1);
  history.replaceState(history.state, '', location.pathname + location.search);
  return parseGmailReturn(fragment, sessionStorage);
}
