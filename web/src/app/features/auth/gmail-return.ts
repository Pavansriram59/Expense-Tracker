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
    // Security note: carries only the short-lived, single-use, session-bound opaque proof
    // (never an OAuth code or provider token), avoiding Chrome's HTTPS intent:// Play Store fallback.
    return this.sanitizer.bypassSecurityTrustUrl(`truespend://gmail#${raw}`);
  }
}

function readStatus(): 'authorized' | 'denied' | 'error' | 'unknown' {
  const raw = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : '';
  const value = new URLSearchParams(raw).get('status');
  if (value === 'authorized' || value === 'denied') return value;
  return value ? 'error' : 'unknown';
}
