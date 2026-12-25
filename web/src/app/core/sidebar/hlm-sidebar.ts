// Adapted from the Spartan CLI alpha.707 Helm Sidebar templates; see LICENSE.md.
import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, Directive, inject, input, output } from '@angular/core';
import { BrnSheet, BrnSheetClose, BrnSheetContent } from '@spartan-ng/brain/sheet';
import { BrnTooltip, provideBrnTooltipDefaultOptions } from '@spartan-ng/brain/tooltip';
import { FaIconComponent } from '@fortawesome/angular-fontawesome';
import { HlmButton } from '../../shared/helm-controls';
import { icons } from '../../shared/icons';
import { HlmSidebarService } from './hlm-sidebar.service';

/** Spartan Helm sidebar, using the pinned Brain Sheet on mobile. */
@Component({
  selector: 'hlm-sidebar',
  imports: [NgTemplateOutlet, BrnSheet, BrnSheetContent, BrnSheetClose, HlmButton, FaIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './hlm-sidebar.html',
  styleUrl: './hlm-sidebar.css',
  host: {
    '[attr.data-state]': 'sidebar.state()',
    '[attr.data-mobile]': 'sidebar.isMobile()',
  },
})
export class HlmSidebar {
  protected readonly sidebar = inject(HlmSidebarService);
  protected readonly closeIcon = icons.close;
  readonly mobileClosed = output<void>();
}

/** Layout wrapper for the sidebar and shrinking workspace. */
@Directive({
  selector: '[hlmSidebarWrapper]',
  host: { 'data-slot': 'sidebar-wrapper' },
})
export class HlmSidebarWrapper {}

/** Spartan Sidebar trigger, skinned with the shared TrueSpend Helm button. */
@Directive({
  selector: 'button[hlmSidebarTrigger]',
  hostDirectives: [HlmButton],
  host: {
    'data-slot': 'sidebar-trigger',
    '(click)': 'sidebar.toggleSidebar()',
  },
})
export class HlmSidebarTrigger {
  protected readonly sidebar = inject(HlmSidebarService);
}

/** Structural Helm slots for branding, scrollable navigation, groups and workspace context. */
@Directive({ selector: '[hlmSidebarHeader]', host: { 'data-slot': 'sidebar-header' } })
export class HlmSidebarHeader {}

@Directive({ selector: '[hlmSidebarContent]', host: { 'data-slot': 'sidebar-content' } })
export class HlmSidebarContent {}

@Directive({ selector: '[hlmSidebarGroup]', host: { 'data-slot': 'sidebar-group' } })
export class HlmSidebarGroup {}

@Directive({ selector: '[hlmSidebarGroupLabel]', host: { 'data-slot': 'sidebar-group-label' } })
export class HlmSidebarGroupLabel {}

@Directive({ selector: 'ul[hlmSidebarMenu]', host: { 'data-slot': 'sidebar-menu' } })
export class HlmSidebarMenu {}

@Directive({ selector: 'li[hlmSidebarMenuItem]', host: { 'data-slot': 'sidebar-menu-item' } })
export class HlmSidebarMenuItem {}

@Directive({ selector: '[hlmSidebarFooter]', host: { 'data-slot': 'sidebar-footer' } })
export class HlmSidebarFooter {}

/** Navigation link with the official Sidebar active and tooltip slots. */
@Directive({
  selector: 'a[hlmSidebarMenuButton]',
  providers: [provideBrnTooltipDefaultOptions({
    position: 'right', showDelay: 150, tooltipContentClasses: 'finance-tooltip',
  })],
  hostDirectives: [{ directive: BrnTooltip, inputs: ['brnTooltip: tooltip', 'tooltipDisabled'] }],
  host: { 'data-slot': 'sidebar-menu-button', '[attr.data-active]': 'isActive()' },
})
export class HlmSidebarMenuButton {
  readonly isActive = input(false);
}

export const HlmSidebarImports = [
  HlmSidebar, HlmSidebarWrapper, HlmSidebarTrigger, HlmSidebarHeader, HlmSidebarContent,
  HlmSidebarGroup, HlmSidebarGroupLabel, HlmSidebarMenu, HlmSidebarMenuItem,
  HlmSidebarFooter, HlmSidebarMenuButton,
] as const;
