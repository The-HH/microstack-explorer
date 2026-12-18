import { HttpErrorResponse } from '@angular/common/http';
import { CommonModule } from '@angular/common';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, startWith, switchMap } from 'rxjs';
import {
  formatAppDateKey,
  formatAppMonthYear,
  formatAppShortDateRange,
} from '../../../../shared/date-time';
import { ConsumptionResponse, HourKey } from '../core/api/consumption.models';
import { ConsumptionDataCache } from '../core/api/consumption-data-cache';
import {
  ConsumptionTimeRange,
  createConsumptionTimeRange,
  currentDayKey,
  earliestSelectableDay,
} from '../features/consumption/time-range-selector/consumption-time-range';
import { TimeRangeSelector } from '../features/consumption/time-range-selector/time-range-selector';
import {
  ConsumptionChartData,
  ConsumptionChartDataBuilder,
} from '../features/consumption/consumption-cost-chart/consumption-chart-data.builder';

type RequestState =
  | { status: 'loading' }
  | { status: 'empty'; response: ConsumptionResponse }
  | { status: 'success'; response: ConsumptionResponse }
  | { status: 'error'; message: string; statusCode?: number };

interface PlotPoint {
  index: number;
  label: string;
  tooltipLabel: string;
  consumption: number | null;
  cost: number | null;
  x: number;
  slotX: number;
  slotWidth: number;
  barX: number;
  barY: number;
  barWidth: number;
  barHeight: number;
  costY: number;
}

const CHART = { left: 58, right: 944, top: 42, bottom: 276, height: 234 };
const MAX_FIXED_PRICE_CENTS_PER_KWH = 1000;

@Component({
  imports: [CommonModule, TimeRangeSelector],
  selector: 'app-consumption-dashboard',
  styleUrl: './consumption-dashboard.css',
  templateUrl: './consumption-dashboard.html',
})
export class ConsumptionDashboard {
  readonly eic = input.required<string>();
  readonly eics = input<string[]>([]);
  readonly eicChange = output<string>();
  readonly accessToken = input.required<string>();
  private readonly consumptionData = inject(ConsumptionDataCache);
  private readonly chartBuilder = inject(ConsumptionChartDataBuilder);

  protected readonly selectedRange = signal<ConsumptionTimeRange>(
    createConsumptionTimeRange('DAY', currentDayKey()),
  );
  protected readonly fixedPriceCentsPerKwh = signal(45);
  protected readonly priceInputText = signal('45');
  protected readonly priceInputMessage = signal('');
  protected readonly activeIndex = signal<number | null>(null);
  protected readonly chartDataTableOpen = signal(false);
  protected readonly downloading = signal(false);
  protected readonly downloadError = signal('');
  protected readonly earliestDay = earliestSelectableDay();
  protected readonly today = currentDayKey();

  private readonly query = computed(() => ({
    eic: this.eic(),
    token: this.accessToken(),
    range: this.selectedRange(),
  }));

  protected readonly requestState = toSignal(
    toObservable(this.query).pipe(
      switchMap(({ eic, token, range }) => {
        return this.consumptionData
          .get(eic, token, range.startDate, range.endDate, this.today)
          .pipe(
            switchMap((response) =>
              of(
                Object.keys(response.consumptionByYears ?? {}).length === 0
                  ? ({ status: 'empty', response } as const)
                  : ({ status: 'success', response } as const),
              ),
            ),
            catchError((error: unknown) =>
              of({ status: 'error', ...this.toError(error) } as const),
            ),
            startWith({ status: 'loading' } as const),
          );
      }),
    ),
    { initialValue: { status: 'loading' } as RequestState },
  );

  protected readonly chartData = computed<ConsumptionChartData | null>(() => {
    const state = this.requestState();
    if (state.status !== 'success' && state.status !== 'empty') return null;
    return this.chartBuilder.build(
      state.response,
      this.selectedRange(),
      this.fixedPriceCentsPerKwh(),
    );
  });

  protected readonly periodLabel = computed(() => formatPeriodLabel(this.selectedRange()));
  protected readonly consumptionUnit = computed(() =>
    this.chartData()?.consumptionKwh.some((value) => value !== null && value >= 1000)
      ? 'MWh'
      : 'kWh',
  );
  protected readonly summaryConsumptionUnit = computed(() =>
    (this.chartData()?.totalConsumptionKwh ?? 0) >= 1000 ? 'MWh' : 'kWh',
  );
  protected readonly consumptionTotal = computed(() => {
    const totalKwh = this.chartData()?.totalConsumptionKwh ?? 0;
    return this.summaryConsumptionUnit() === 'MWh' ? totalKwh / 1000 : totalKwh;
  });
  protected readonly plotMaxConsumption = computed(() => {
    const data = this.chartData();
    const values = data?.consumptionKwh ?? [];
    return niceMaximum(
      Math.max(
        0,
        ...values.map((value) => (value === null ? 0 : this.toDisplayConsumption(value))),
      ),
    );
  });
  protected readonly plotMaxCost = computed(() =>
    niceMaximum(Math.max(0, ...(this.chartData()?.cost ?? []).map((value) => value ?? 0))),
  );
  protected readonly ticks = computed(() =>
    Array.from({ length: 6 }, (_, index) => ({
      y: CHART.bottom - (CHART.height * index) / 5,
      consumption: (this.plotMaxConsumption() * index) / 5,
      cost: (this.plotMaxCost() * index) / 5,
    })),
  );
  protected readonly plotPoints = computed<PlotPoint[]>(() => {
    const data = this.chartData();
    if (!data?.categories.length) return [];
    const count = data.categories.length;
    const slotWidth = (CHART.right - CHART.left) / count;
    return data.categories.map((label, index) => {
      const consumptionKwh = data.consumptionKwh[index] ?? null;
      const consumption =
        consumptionKwh === null ? null : this.toDisplayConsumption(consumptionKwh);
      const cost = data.cost[index] ?? null;
      const x = CHART.left + slotWidth * (index + 0.5);
      const barHeight =
        consumption === null ? 0 : (consumption / this.plotMaxConsumption()) * CHART.height;
      return {
        index,
        label,
        tooltipLabel: data.tooltipLabels[index] ?? label,
        consumption,
        cost,
        x,
        slotX: CHART.left + slotWidth * index,
        slotWidth,
        barX: x - Math.min(54, slotWidth * 0.62) / 2,
        barY: CHART.bottom - barHeight,
        barWidth: Math.min(54, slotWidth * 0.62),
        barHeight,
        costY:
          cost === null ? CHART.bottom : CHART.bottom - (cost / this.plotMaxCost()) * CHART.height,
      };
    });
  });
  protected readonly costPath = computed(() => {
    let drawing = false;
    return this.plotPoints()
      .map((point) => {
        if (point.cost === null) {
          drawing = false;
          return '';
        }
        const command = `${drawing ? 'L' : 'M'}${point.x.toFixed(2)},${point.costY.toFixed(2)}`;
        drawing = true;
        return command;
      })
      .filter(Boolean)
      .join(' ');
  });
  protected readonly activePoint = computed(() => {
    const index = this.activeIndex();
    return index === null ? null : (this.plotPoints()[index] ?? null);
  });
  protected readonly tooltipLeft = computed(() => {
    const point = this.activePoint();
    if (!point) return '50%';
    const percent = ((point.x - CHART.left) / (CHART.right - CHART.left)) * 100;
    return `${Math.max(3, Math.min(97, percent))}%`;
  });
  protected readonly accessibleRows = computed(() => {
    const data = this.chartData();
    if (!data) return [];
    return data.categories.map((period, index) => {
      const consumption = data.consumptionKwh[index];
      const cost = data.cost[index];
      return {
        period: data.tooltipLabels[index] ?? period,
        consumption:
          consumption === null || consumption === undefined
            ? 'Andmed puuduvad'
            : this.formatTableConsumption(consumption),
        cost: cost === null || cost === undefined ? 'Andmed puuduvad' : cost.toFixed(2),
      };
    });
  });

  protected onRangeChange(range: ConsumptionTimeRange): void {
    this.activeIndex.set(null);
    this.selectedRange.set(range);
  }

  protected onChartDataTableToggle(event: Event): void {
    this.chartDataTableOpen.set((event.currentTarget as HTMLDetailsElement).open);
  }

  protected selectEic(event: Event): void {
    this.eicChange.emit((event.target as HTMLSelectElement).value);
  }

  protected onPriceInput(event: Event): void {
    const input = event.currentTarget as HTMLInputElement;
    const candidate = input.value;
    const price = candidate === '' ? 0 : Number(candidate);
    if (
      !/^\d*$/.test(candidate) ||
      !Number.isSafeInteger(price) ||
      price > MAX_FIXED_PRICE_CENTS_PER_KWH
    ) {
      input.value = this.priceInputText();
      this.priceInputMessage.set('Sisesta täisarv vahemikus 0–1000 senti kilovatt-tunni kohta.');
      return;
    }
    this.priceInputMessage.set('');
    this.priceInputText.set(candidate);
    this.fixedPriceCentsPerKwh.set(price);
  }

  protected showTooltip(index: number): void {
    this.activeIndex.set(index);
  }

  protected hideTooltip(): void {
    this.activeIndex.set(null);
  }

  protected downloadHistory(): void {
    if (this.downloading()) return;
    this.downloading.set(true);
    this.downloadError.set('');
    this.consumptionData
      .get(this.eic(), this.accessToken(), this.earliestDay, this.today, this.today)
      .subscribe({
        next: (response) => {
          const hours = Array.from({ length: 24 }, (_, index) =>
            String(index + 1).padStart(2, '0'),
          );
          const rows = [
            ['Kuupäev', ...hours.map((hour) => `Tund ${hour} (kWh)`), 'Päeva summa (kWh)'],
          ];
          const days = Object.values(response.consumptionByYears ?? {})
            .flatMap((year) => Object.values(year?.consumptionByMonths ?? {}))
            .flatMap((month) => Object.entries(month?.consumptionByDays ?? {}))
            .filter((entry) => Boolean(entry[1]))
            .sort(([left], [right]) => right.localeCompare(left));
          for (const [date, day] of days) {
            rows.push([
              date,
              ...hours.map((hour) =>
                formatUiNumber(day?.hourConsumptionIntervals?.[hour as HourKey]),
              ),
              formatUiNumber(day?.consumptionSum),
            ]);
          }
          const csv = `\uFEFF${rows.map((row) => row.map(csvCell).join(',')).join('\r\n')}`;
          const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
          const anchor = document.createElement('a');
          anchor.href = url;
          anchor.download = `consumption-history-${this.earliestDay}-${this.today}.csv`;
          document.body.append(anchor);
          anchor.click();
          anchor.remove();
          window.setTimeout(() => URL.revokeObjectURL(url), 1000);
          this.downloading.set(false);
        },
        error: () => {
          this.downloadError.set('Ajaloo allalaadimine ebaõnnestus. Proovi hiljem uuesti.');
          this.downloading.set(false);
        },
      });
  }

  private toDisplayConsumption(value: number): number {
    return this.consumptionUnit() === 'MWh' ? value / 1000 : value;
  }

  private formatTableConsumption(valueKwh: number): string {
    return this.toDisplayConsumption(valueKwh).toFixed(3);
  }

  private toError(error: unknown): { message: string; statusCode?: number } {
    if (!(error instanceof HttpErrorResponse))
      return { message: 'Tarbimisandmete laadimine ebaõnnestus.' };
    if (error.status === 401)
      return { message: 'Sisselogimine aegus. Ava vaade shellist uuesti.', statusCode: 401 };
    if (error.status === 403)
      return { message: 'Sul puudub ligipääs sellele EIC-le.', statusCode: 403 };
    if (error.status === 404) {
      return {
        message: 'Selle EIC kohta ei leitud mõõtepunkti või tarbimisandmeid.',
        statusCode: 404,
      };
    }
    if (error.status === 0 || error.status >= 500) {
      return { message: 'Elektriandmete teenusega ei saadud ühendust.', statusCode: error.status };
    }
    return {
      message: `Päring ebaõnnestus (HTTP ${error.status}). Kontrolli perioodi.`,
      statusCode: error.status,
    };
  }
}

function niceMaximum(value: number): number {
  if (value <= 0) return 1;
  const exponent = Math.floor(Math.log10(value));
  const magnitude = 10 ** exponent;
  const fraction = value / magnitude;
  const niceFraction = fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 5 ? 5 : 10;
  return niceFraction * magnitude;
}

function formatPeriodLabel(range: ConsumptionTimeRange): string {
  if (range.timeScale === 'YEAR') return range.timeFrame;
  if (range.timeScale === 'MONTH') {
    const [year, month] = range.timeFrame.split('-').map(Number);
    return formatAppMonthYear(month, year);
  }
  if (range.timeScale === 'WEEK') {
    return `${range.timeFrame} · ${formatAppShortDateRange(range.startDate, range.endDate)}`;
  }
  const start = formatAppDateKey(range.startDate);
  const end = formatAppDateKey(range.endDate);
  return start === end ? start : `${start} – ${end}`;
}

function csvCell(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replaceAll('"', '""')}"` : value;
}

function formatUiNumber(value: number | undefined): string {
  if (value === undefined) return '';
  const rounded = Math.round((value + Number.EPSILON) * 100) / 100;
  return rounded.toFixed(2);
}
