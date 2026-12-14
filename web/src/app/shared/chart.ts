import { Component, DestroyRef, ElementRef, afterNextRender, effect, inject, input, signal, viewChild } from '@angular/core';
import { BarChart, PieChart } from 'echarts/charts';
import { GridComponent, TooltipComponent } from 'echarts/components';
import { EChartsType, init, use } from 'echarts/core';
import { CanvasRenderer } from 'echarts/renderers';
import type { EChartsOption } from 'echarts';
import { StateMessage } from './state-message';

use([BarChart, PieChart, GridComponent, TooltipComponent, CanvasRenderer]);

/** Resizable ECharts canvas with a textual equivalent provided by its parent. */
@Component({
  selector: 'app-chart',
  imports: [StateMessage],
  template: `<div #plot class="chart" aria-hidden="true" [hidden]="failed()"></div>
    @if (failed()) { <app-state-message kind="error" title="Chart unavailable" message="The figures are listed below." /> }`,
})
export class Chart {
  readonly options = input.required<EChartsOption>();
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
    effect(() => this.chart()?.setOption(this.options(), { notMerge: true }));
  }
}
