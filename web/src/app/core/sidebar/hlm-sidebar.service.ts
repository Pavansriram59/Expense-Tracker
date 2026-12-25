import { afterNextRender, computed, DestroyRef, DOCUMENT, inject, Injectable, signal } from '@angular/core';

const cookieName = 'truespend_sidebar';

/** Spartan Sidebar state, scoped to the authenticated shell. */
@Injectable()
export class HlmSidebarService {
  private readonly document = inject(DOCUMENT);
  private readonly expanded = signal(!this.document.cookie.split(';').some(
    cookie => cookie.trim() === cookieName + '=false',
  ));
  private readonly mobile = signal(false);
  private readonly mobileOpen = signal(false);

  readonly open = this.expanded.asReadonly();
  readonly isMobile = this.mobile.asReadonly();
  readonly openMobile = this.mobileOpen.asReadonly();
  readonly state = computed(() => this.open() ? 'expanded' : 'collapsed');

  constructor() {
    const destroy = inject(DestroyRef);
    afterNextRender(() => {
      const viewport = this.document.defaultView?.matchMedia('(max-width: 768px)');
      if (!viewport) return;
      const syncViewport = () => {
        this.mobile.set(viewport.matches);
        if (!viewport.matches) this.setOpenMobile(false);
      };
      syncViewport();
      viewport.addEventListener('change', syncViewport);
      destroy.onDestroy(() => viewport.removeEventListener('change', syncViewport));
    });
  }

  /** Update the modal state independently of the saved desktop preference. */
  setOpenMobile(open: boolean): void {
    this.mobileOpen.set(this.isMobile() && open);
  }

  /** Toggle the sidebar for the current viewport. */
  toggleSidebar(): void {
    if (this.isMobile()) {
      this.setOpenMobile(!this.openMobile());
      return;
    }
    this.expanded.update(open => !open);
    this.document.cookie = `${cookieName}=${this.open()}; Path=/; Max-Age=604800; SameSite=Lax`;
  }
}
