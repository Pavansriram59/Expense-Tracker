import { effect, Injectable, signal } from '@angular/core';

export type Theme = 'light' | 'dark';

/** Persists only the visual theme; the synthetic session is never a credential. */
@Injectable({ providedIn: 'root' })
export class Preferences {
  readonly theme = signal<Theme>(localStorage.getItem('canopy-theme') === 'light' ? 'light' : 'dark');
  readonly signedIn = signal(false);

  constructor() {
    effect(() => {
      const theme = this.theme();
      document.documentElement.dataset['theme'] = theme;
      localStorage.setItem('canopy-theme', theme);
      const canvas = getComputedStyle(document.documentElement).getPropertyValue('--canvas').trim();
      document.querySelector('meta[name="theme-color"]')?.setAttribute('content', canvas);
    });
  }

  /** Toggle between the two contrast palettes. */
  toggle(): void { this.theme.update(theme => theme === 'dark' ? 'light' : 'dark'); }
}
