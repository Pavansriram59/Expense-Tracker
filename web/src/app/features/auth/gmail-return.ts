import { Component, inject } from '@angular/core';
import { DomSanitizer, SafeUrl } from '@angular/platform-browser';
import { RouterLink } from '@angular/router';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { HlmButton } from '../../shared/helm-controls';
import { icons } from '../../shared/icons';

const FRAGMENT_PATTERN = /^[A-Za-z0-9_=&-]+$/;

/** Bridges Chrome OAuth redirects back into the Android app with the proof fragment intact. */
@Component({
  imports: [RouterLink, HlmButton, FaIconComponent],
  styleUrl: './gmail-return.css',
  templateUrl: './gmail-return.html',
})
export class GmailReturn {
  readonly brandIcon = icons.brand;
  private readonly sanitizer = inject(DomSanitizer);
  readonly status = readStatus();
  readonly appUrl: SafeUrl | null = this.buildIntentUrl();

  private buildIntentUrl(): SafeUrl | null {
    if (window.location.protocol !== 'https:') return null;
    const raw = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : '';
    if (!raw || !FRAGMENT_PATTERN.test(raw)) return null;
    const host = window.location.hostname;
    const url = `intent://${host}/gmail#Intent;scheme=https;package=com.financetracker.debug;S.truespend_gmail_fragment=${encodeURIComponent(raw)};end`;
    return this.sanitizer.bypassSecurityTrustUrl(url);
  }
}

function readStatus(): 'authorized' | 'denied' | 'error' | 'unknown' {
  const raw = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : '';
  const value = new URLSearchParams(raw).get('status');
  if (value === 'authorized' || value === 'denied') return value;
  return value ? 'error' : 'unknown';
}
