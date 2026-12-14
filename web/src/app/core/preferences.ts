import { effect, Injectable, signal } from '@angular/core';

export type Theme = 'light' | 'dark';

/** Persists only the visual theme; the synthetic session is never a credential. */
@Injectable({ providedIn: 'root' })
export class Preferences {
  readonly theme = signal<Theme>(localStorage.getItem('canopy-theme') === 'dark' ? 'dark' : 'light');
  readonly signedIn = signal(false);

  constructor() {
    effect(() => {
      document.documentElement.dataset['theme'] = this.theme();
      localStorage.setItem('canopy-theme', this.theme());
    });
  }

  /** Toggle between the two contrast palettes. */
  toggle(): void { this.theme.update(theme => theme === 'dark' ? 'light' : 'dark'); }
}
