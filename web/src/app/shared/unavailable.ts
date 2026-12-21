import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

/** Live-mode placeholder for features not connected in Phase 5B. */
@Component({
  styleUrl: './unavailable.css', templateUrl: './unavailable.html',
})
export class Unavailable {
  readonly title = inject(ActivatedRoute).snapshot.title;
}
