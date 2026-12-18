import {
  Component,
  computed,
  ElementRef,
  HostListener,
  output,
  signal,
  ViewChild,
} from '@angular/core';
import { DayKey } from '../../../core/api/consumption.models';
import {
  appDateTimeFormatter,
  formatAppDateKey,
  formatAppMonth,
  formatAppMonthYear,
  formatAppShortDateRange,
} from '../../../../../../shared/date-time';
import {
  ConsumptionTimeRange,
  currentDayKey,
  createConsumptionTimeRange,
  earliestSelectableDay,
  firstSelectableWeekDay,
  getIsoWeekKey,
  parseDayKey,
  toDayKey,
} from './consumption-time-range';

type TimeScale = ConsumptionTimeRange['timeScale'];
interface CalendarDay {
  key: DayKey;
  number: number;
  inMonth: boolean;
  disabled: boolean;
  selected: boolean;
}

@Component({
  imports: [],
  selector: 'app-time-range-selector',
  styleUrl: './time-range-selector.css',
  templateUrl: './time-range-selector.html',
})
export class TimeRangeSelector {
  @ViewChild('dateTrigger') private dateTrigger?: ElementRef<HTMLButtonElement>;
  readonly rangeChange = output<ConsumptionTimeRange>();
  protected readonly timeScale = signal<TimeScale>('DAY');
  protected readonly selectedDate = signal<DayKey>(currentDayKey());
  protected readonly minDay = earliestSelectableDay();
  protected readonly maxDay = currentDayKey();
  protected readonly minFrame = computed(() => this.frameForDate(this.minDay));
  protected readonly maxFrame = computed(() => this.frameForDate(this.maxDay));
  protected readonly canGoPrevious = computed(() => this.frameValue() !== this.minFrame());
  protected readonly canGoNext = computed(() => this.frameValue() !== this.maxFrame());
  protected readonly frameValue = computed(() => this.frameForDate(this.selectedDate()));
  protected readonly frameLabel = computed(() => {
    const scale = this.timeScale();
    const range = createConsumptionTimeRange(scale, this.selectedDate());
    if (scale === 'DAY') return formatAppDateKey(range.startDate);
    if (scale === 'WEEK') {
      return formatAppShortDateRange(range.startDate, range.endDate);
    }
    if (scale === 'MONTH') {
      const [year, month] = range.timeFrame.split('-').map(Number);
      return formatAppMonthYear(month, year);
    }
    return range.timeFrame;
  });
  protected readonly calendarOpen = signal(false);
  protected readonly viewMonth = signal(this.monthStart(this.selectedDate()));
  protected readonly viewYear = signal(Number(this.selectedDate().slice(0, 4)));
  protected readonly monthOptions = Array.from({ length: 12 }, (_, index) => ({
    key: String(index + 1).padStart(2, '0'),
    label: formatAppMonth(index + 1),
  }));
  protected readonly yearOptions = Array.from(
    { length: Number(this.maxDay.slice(0, 4)) - Number(this.minDay.slice(0, 4)) + 1 },
    (_, index) => Number(this.minDay.slice(0, 4)) + index,
  );
  protected readonly monthLabel = computed(() => {
    const date = parseDayKey(this.viewMonth());
    return appDateTimeFormatter({
      month: 'long',
      year: 'numeric',
    }).format(date);
  });
  protected readonly canViewPreviousMonth = computed(() =>
    this.timeScale() === 'DAY' || this.timeScale() === 'WEEK'
      ? this.viewMonth() > this.monthStart(this.minDay)
      : this.viewYear() > Number(this.minDay.slice(0, 4)),
  );
  protected readonly canViewNextMonth = computed(() =>
    this.timeScale() === 'DAY' || this.timeScale() === 'WEEK'
      ? this.viewMonth() < this.monthStart(this.maxDay)
      : this.viewYear() < Number(this.maxDay.slice(0, 4)),
  );
  protected readonly calendarRows = computed(() => {
    const firstOfMonth = parseDayKey(this.viewMonth());
    const calendarStart = new Date(firstOfMonth);
    calendarStart.setUTCDate(1 - ((firstOfMonth.getUTCDay() + 6) % 7));
    const rows: CalendarDay[][] = [];

    for (let week = 0; week < 6; week++) {
      const row: CalendarDay[] = [];
      for (let weekday = 0; weekday < 7; weekday++) {
        const date = new Date(calendarStart);
        date.setUTCDate(calendarStart.getUTCDate() + week * 7 + weekday);
        const key = toDayKey(date);
        const frame = this.frameForDate(key);
        row.push({
          key,
          number: date.getUTCDate(),
          inMonth: key.slice(0, 7) === this.viewMonth().slice(0, 7),
          disabled:
            this.timeScale() === 'WEEK'
              ? frame < this.minFrame() || frame > this.maxFrame()
              : key < this.minDay || key > this.maxDay,
          selected:
            this.timeScale() === 'WEEK' ? frame === this.frameValue() : key === this.selectedDate(),
        });
      }
      rows.push(row);
    }
    return rows;
  });

  protected setTimeScale(timeScale: TimeScale): void {
    this.timeScale.set(timeScale);
    this.viewMonth.set(this.monthStart(this.selectedDate()));
    this.viewYear.set(Number(this.selectedDate().slice(0, 4)));
    this.calendarOpen.set(false);
    this.emitRange();
  }

  protected toggleCalendar(): void {
    if (this.calendarOpen()) {
      this.closeCalendar();
      return;
    }
    this.calendarOpen.set(true);
    this.viewMonth.set(this.monthStart(this.selectedDate()));
    this.viewYear.set(Number(this.selectedDate().slice(0, 4)));
  }

  @HostListener('keydown.escape')
  protected closeCalendar(): void {
    const wasOpen = this.calendarOpen();
    this.calendarOpen.set(false);
    if (wasOpen) this.dateTrigger?.nativeElement.focus();
  }

  protected moveCalendarMonth(direction: -1 | 1): void {
    if (direction < 0 && !this.canViewPreviousMonth()) return;
    if (direction > 0 && !this.canViewNextMonth()) return;
    if (this.timeScale() === 'DAY' || this.timeScale() === 'WEEK') {
      const month = parseDayKey(this.viewMonth());
      month.setUTCMonth(month.getUTCMonth() + direction);
      this.viewMonth.set(this.monthStart(toDayKey(month)));
    } else {
      this.viewYear.update((year) => year + direction);
    }
  }

  protected selectCalendarDay(day: CalendarDay): void {
    if (day.disabled) return;
    const selected =
      this.timeScale() === 'WEEK' ? firstSelectableWeekDay(day.key, this.minDay) : day.key;
    this.selectedDate.set(selected);
    this.closeCalendar();
    this.emitRange();
  }

  protected selectMonth(month: string): void {
    const candidate = `${this.viewYear()}-${month}-01` as DayKey;
    this.selectBoundedDate(candidate);
  }

  protected selectYear(year: number): void {
    this.selectBoundedDate(`${year}-01-01` as DayKey);
  }

  protected movePeriod(direction: -1 | 1): void {
    if ((direction < 0 && !this.canGoPrevious()) || (direction > 0 && !this.canGoNext())) return;
    const current = parseDayKey(this.selectedDate());
    switch (this.timeScale()) {
      case 'DAY':
        current.setUTCDate(current.getUTCDate() + direction);
        break;
      case 'WEEK':
        current.setUTCDate(current.getUTCDate() + direction * 7);
        break;
      case 'MONTH':
        current.setUTCDate(1);
        current.setUTCMonth(current.getUTCMonth() + direction);
        break;
      case 'YEAR':
        current.setUTCFullYear(current.getUTCFullYear() + direction, 0, 1);
        break;
    }
    this.selectedDate.set(toDayKey(current));
    this.viewMonth.set(this.monthStart(this.selectedDate()));
    this.emitRange();
  }

  private emitRange(): void {
    this.rangeChange.emit(createConsumptionTimeRange(this.timeScale(), this.selectedDate()));
  }

  private frameForDate(day: DayKey): string {
    switch (this.timeScale()) {
      case 'DAY':
        return day;
      case 'WEEK':
        return getIsoWeekKey(parseDayKey(day));
      case 'MONTH':
        return day.slice(0, 7);
      case 'YEAR':
        return day.slice(0, 4);
    }
  }

  private monthStart(day: DayKey): DayKey {
    return `${day.slice(0, 7)}-01` as DayKey;
  }

  private selectBoundedDate(candidate: DayKey): void {
    const selected =
      candidate < this.minDay ? this.minDay : candidate > this.maxDay ? this.maxDay : candidate;
    this.selectedDate.set(selected);
    this.closeCalendar();
    this.emitRange();
  }
}
