import { Preferences } from '../core/preferences';
import { Component, DestroyRef, ElementRef, afterNextRender, afterRenderEffect, inject, input, signal, viewChild } from '@angular/core';
import { BarChart, LineChart, PieChart } from 'echarts/charts';
import { GridComponent, TooltipComponent } from 'echarts/components';
import { EChartsType, init, use } from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import type { EChartsOption, XAXisComponentOption, YAXisComponentOption } from 'echarts';
import { StateMessage } from './state-message';

use([BarChart, LineChart, PieChart, GridComponent, TooltipComponent, CanvasRenderer]);

/** Resizable ECharts canvas with a textual equivalent provided by its parent. */
@Component({
  selector: 'app-chart',
  imports: [StateMessage],
  styleUrl: './chart.css', templateUrl: './chart.html',
  host: { '[class.compact]': 'compact()' },
})
export class Chart {
  readonly options = input.required<EChartsOption>();
  readonly compact = input(false);
  private readonly preferences = inject(Preferences);
  readonly failed = signal(false);
  private readonly plot = viewChild.required<ElementRef<HTMLDivElement>>('plot');
  private readonly chart = signal<EChartsType | null>(null);
  private readonly destroy = inject(DestroyRef);

  constructor() {
    afterNextRender(() => {
      const element = this.plot().nativeElement;
      try {
        const chart = init(element);
        const observer = new ResizeObserver(() => chart.resize());
        observer.observe(element);
        this.chart.set(chart);
        this.destroy.onDestroy(() => { observer.disconnect(); chart.dispose(); });
      } catch {
        this.failed.set(true);
      }
    });
    afterRenderEffect(() => {
      this.preferences.theme();
      const chart = this.chart();
      if (!chart) return;
      const css = getComputedStyle(this.plot().nativeElement);
      const token = (name: string) => css.getPropertyValue(name).trim();
      const axis = {
        axisLine: { lineStyle: { color: token('--line-strong') } },
        splitLine: { lineStyle: { color: token('--line') } },
      };
      const styleAxis = <T extends XAXisComponentOption | YAXisComponentOption>(item: T) => ({
        ...axis, ...item,
        axisLabel: { color: token('--subtle'), ...item.axisLabel },
      });
      const options = this.options();
      chart.setOption({
        color: Array.from({ length: 5 }, (_, i) => token('--chart-' + (i + 1))),
        textStyle: { color: token('--text') },
        ...options,
        tooltip: {
          backgroundColor: token('--surface-overlay'), borderColor: token('--line-strong'),
          textStyle: { color: token('--text') }, confine: true, renderMode: 'richText',
          ...options.tooltip,
        },
        animation: !matchMedia('(prefers-reduced-motion: reduce)').matches && !this.compact() && (options.animation ?? true),
        animationDuration: 180,
        animationDurationUpdate: 120,
        xAxis: options.xAxis ? [options.xAxis].flat().map(styleAxis) : undefined,
        yAxis: options.yAxis ? [options.yAxis].flat().map(styleAxis) : undefined,
      }, { notMerge: true });
    });
  }
}
