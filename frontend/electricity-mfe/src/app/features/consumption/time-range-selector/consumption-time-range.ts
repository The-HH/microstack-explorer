import { DayKey, MonthKey, WeekKey, YearKey } from '../../../core/api/consumption.models';
import { APP_LOCALE, APP_TIME_ZONE } from '../../../../../../shared/date-time';

export type ConsumptionTimeRange =
  | { timeScale: 'DAY'; timeFrame: DayKey; startDate: DayKey; endDate: DayKey }
  | { timeScale: 'WEEK'; timeFrame: WeekKey; startDate: DayKey; endDate: DayKey }
  | { timeScale: 'MONTH'; timeFrame: MonthKey; startDate: DayKey; endDate: DayKey }
  | { timeScale: 'YEAR'; timeFrame: YearKey; startDate: DayKey; endDate: DayKey };

const TALLINN_DATE_FORMATTER = new Intl.DateTimeFormat(APP_LOCALE, {
  timeZone: APP_TIME_ZONE,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});
const TALLINN_HOUR_FORMATTER = new Intl.DateTimeFormat(APP_LOCALE, {
  timeZone: APP_TIME_ZONE,
  hour: '2-digit',
  hourCycle: 'h23',
});

export function currentDayKey(now = new Date()): DayKey {
  const year = datePart(now, 'year');
  const month = datePart(now, 'month');
  const day = datePart(now, 'day');
  return `${year}-${month}-${day}` as DayKey;
}

export function earliestSelectableDay(now = new Date()): DayKey {
  return `${Number(datePart(now, 'year')) - 2}-01-01` as DayKey;
}

export function currentHourInTallinn(now = new Date()): number {
  return Number(
    TALLINN_HOUR_FORMATTER.formatToParts(now).find((part) => part.type === 'hour')?.value ?? 0,
  );
}

function datePart(now: Date, type: 'year' | 'month' | 'day'): string {
  return TALLINN_DATE_FORMATTER.formatToParts(now).find((part) => part.type === type)?.value ?? '';
}

export function createConsumptionTimeRange(
  timeScale: ConsumptionTimeRange['timeScale'],
  selectedDate: DayKey,
  now = new Date(),
): ConsumptionTimeRange {
  const minDay = earliestSelectableDay(now);
  const maxDay = currentDayKey(now);
  const boundedDate =
    selectedDate < minDay ? minDay : selectedDate > maxDay ? maxDay : selectedDate;
  const date = parseDayKey(boundedDate);
  const year = String(date.getUTCFullYear());
  const month = String(date.getUTCMonth() + 1).padStart(2, '0');

  let range: ConsumptionTimeRange;
  switch (timeScale) {
    case 'DAY':
      range = {
        timeScale,
        timeFrame: boundedDate,
        startDate: boundedDate,
        endDate: boundedDate,
      };
      break;
    case 'WEEK': {
      const weekStart = getIsoWeekStart(date);
      const weekEnd = new Date(weekStart);
      weekEnd.setUTCDate(weekStart.getUTCDate() + 6);
      range = {
        timeScale,
        timeFrame: getIsoWeekKey(date),
        startDate: toDayKey(weekStart),
        endDate: toDayKey(weekEnd),
      };
      break;
    }
    case 'MONTH': {
      const startDate = `${year}-${month}-01` as DayKey;
      const endDate = toDayKey(
        new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 0)),
      );
      range = {
        timeScale,
        timeFrame: `${year}-${month}` as MonthKey,
        startDate,
        endDate,
      };
      break;
    }
    case 'YEAR': {
      const startDate = `${year}-01-01` as DayKey;
      const endDate = `${year}-12-31` as DayKey;
      range = { timeScale, timeFrame: year as YearKey, startDate, endDate };
      break;
    }
  }

  return {
    ...range,
    startDate: range.startDate < minDay ? minDay : range.startDate,
    endDate: range.endDate > maxDay ? maxDay : range.endDate,
  };
}

export function parseDayKey(dayKey: DayKey): Date {
  const [year, month, day] = dayKey.split('-').map(Number);
  return new Date(Date.UTC(year, month - 1, day));
}

export function toDayKey(date: Date): DayKey {
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}-${String(date.getUTCDate()).padStart(2, '0')}` as DayKey;
}

export function firstSelectableWeekDay(day: DayKey, minDay = earliestSelectableDay()): DayKey {
  const monday = parseDayKey(day);
  monday.setUTCDate(monday.getUTCDate() - ((monday.getUTCDay() + 6) % 7));
  const weekStart = toDayKey(monday);
  return weekStart < minDay ? minDay : weekStart;
}

export function getIsoWeekKey(date: Date): WeekKey {
  const thursday = new Date(date);
  thursday.setUTCDate(date.getUTCDate() + 3 - ((date.getUTCDay() + 6) % 7));
  const weekYear = thursday.getUTCFullYear();
  const firstDayOfYear = new Date(Date.UTC(weekYear, 0, 1));
  const week = Math.ceil(((thursday.getTime() - firstDayOfYear.getTime()) / 86400000 + 1) / 7);
  return `${weekYear}-W${String(week).padStart(2, '0')}` as WeekKey;
}

function getIsoWeekStart(date: Date): Date {
  const monday = new Date(date);
  monday.setUTCDate(date.getUTCDate() - ((date.getUTCDay() + 6) % 7));
  return monday;
}
