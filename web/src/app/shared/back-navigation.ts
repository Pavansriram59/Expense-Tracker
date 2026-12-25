import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { faArrowLeft } from '@fortawesome/free-solid-svg-icons';
import { HlmButton } from './helm-controls';
import { HlmTooltip } from './helm-tooltip';

/** An icon-only link to the page's explicit return destination. */
@Component({
  selector: 'app-back-navigation',
  imports: [RouterLink, FaIconComponent, HlmButton, HlmTooltip],
  templateUrl: './back-navigation.html',
  styleUrl: './back-navigation.css',
})
export class BackNavigation {
  readonly destination = input.required<string>();
  readonly label = input.required<string>();
  protected readonly arrow = faArrowLeft;
}
