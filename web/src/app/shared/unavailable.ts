import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

/** Live-mode placeholder for features not connected in Phase 5B. */
@Component({
  template: `<div class="page-head"><h1>{{ title }}</h1></div>
    <section class="panel"><p>This feature is not connected to the live workspace yet.</p></section>`,
})
export class Unavailable {
  readonly title = inject(ActivatedRoute).snapshot.title;
}
