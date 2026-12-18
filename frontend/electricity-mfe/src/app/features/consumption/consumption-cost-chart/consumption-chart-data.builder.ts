import { Injectable } from '@angular/core';
import {
  ConsumptionResponse,
  DayKey,
  HourKey,
  MonthKey,
  WeekKey,
  YearKey,
} from '../../../core/api/consumption.models';
import { formatAppDateKey, formatAppMonth } from '../../../../../../shared/date-time';
import {
  ConsumptionTimeRange,
  currentDayKey,
  currentHourInTallinn,
} from '../time-range-selector/consumption-time-range';

export interface ConsumptionChartData {
  categories: string[];
  tooltipLabels: string[];
  consumptionKwh: (number | null)[];
  cost: (number | null)[];
  totalConsumptionKwh: number;
  totalCost: number;
}

@Injectable({ providedIn: 'root' })
export class ConsumptionChartDataBuilder {
  build(
    response: ConsumptionResponse,
    period: ConsumptionTimeRange,
    fixedPriceCentsPerKwh: number,
  ): ConsumptionChartData {
    switch (period.timeScale) {
      case 'DAY':
        return this.buildDay(response, period.timeFrame, fixedPriceCentsPerKwh);
      case 'WEEK':
        return this.buildWeek(response, period.timeFrame, fixedPriceCentsPerKwh);
      case 'MONTH':
        return this.buildMonth(response, period.timeFrame, fixedPriceCentsPerKwh);
      case 'YEAR':
        return this.buildYear(response, period.timeFrame, fixedPriceCentsPerKwh);
    }
  }

  private buildWeek(
    response: ConsumptionResponse,
    weekKey: WeekKey,
    fixedPriceCentsPerKwh: number,
  ): ConsumptionChartData {
    const monday = getMondayOfIsoWeek(weekKey);
    const categories: string[] = [];
    const tooltipLabels: string[] = [];
    const consumptionKwh: (number | null)[] = [];

    for (let dayOffset = 0; dayOffset < 7; dayOffset++) {
      const date = new Date(monday);
      date.setUTCDate(monday.getUTCDate() + dayOffset);
      const dateKey = toDayKey(date);
      categories.push(WEEKDAY_LABELS[dayOffset]);
      tooltipLabels.push(`${WEEKDAY_LABELS[dayOffset]} ${formatAppDateKey(dateKey)}`);
      consumptionKwh.push(getDayConsumption(response, dateKey));
    }

    return createChartData(categories, consumptionKwh, fixedPriceCentsPerKwh, tooltipLabels);
  }

  private buildDay(
    response: ConsumptionResponse,
    dayKey: DayKey,
    fixedPriceCentsPerKwh: number,
  ): ConsumptionChartData {
    const [yearPart, monthPart] = dayKey.split('-');
    const monthKey = `${yearPart}-${monthPart}` as MonthKey;
    const intervals =
      response.consumptionByYears[yearPart as YearKey]?.consumptionByMonths[monthKey]
        ?.consumptionByDays[dayKey]?.hourConsumptionIntervals;
    const categories: string[] = [];
    const tooltipLabels: string[] = [];
    const consumptionKwh: (number | null)[] = [];
    const now = new Date();
    const lastHour = dayKey === currentDayKey(now) ? currentHourInTallinn(now) : 24;

    for (let hour = 1; hour <= 24; hour++) {
      const hourKey = String(hour).padStart(2, '0') as HourKey;
      categories.push(hourKey);
      tooltipLabels.push(`Hour ${hourKey}`);
      consumptionKwh.push(hour <= lastHour ? (intervals?.[hourKey] ?? null) : null);
    }

    return createChartData(categories, consumptionKwh, fixedPriceCentsPerKwh, tooltipLabels);
  }

  private buildMonth(
    response: ConsumptionResponse,
    monthKey: MonthKey,
    fixedPriceCentsPerKwh: number,
  ): ConsumptionChartData {
    const [yearPart, monthPart] = monthKey.split('-');
    const year = Number(yearPart);
    const monthNumber = Number(monthPart);
    const month = response.consumptionByYears[yearPart as YearKey]?.consumptionByMonths[monthKey];
    const days = month?.consumptionByDays ?? {};
    const daysInMonth = new Date(Date.UTC(year, monthNumber, 0)).getUTCDate();
    const categories: string[] = [];
    const tooltipLabels: string[] = [];
    const consumptionKwh: (number | null)[] = [];

    for (let day = 1; day <= daysInMonth; day++) {
      const dayKey = `${yearPart}-${monthPart}-${String(day).padStart(2, '0')}` as DayKey;
      categories.push(String(day).padStart(2, '0'));
      tooltipLabels.push(formatAppDateKey(dayKey));
      consumptionKwh.push(days[dayKey]?.consumptionSum ?? null);
    }

    return createChartData(categories, consumptionKwh, fixedPriceCentsPerKwh, tooltipLabels);
  }

  private buildYear(
    response: ConsumptionResponse,
    yearKey: YearKey,
    fixedPriceCentsPerKwh: number,
  ): ConsumptionChartData {
    const months = response.consumptionByYears[yearKey]?.consumptionByMonths ?? {};
    const monthLabels = Array.from({ length: 12 }, (_, index) =>
      formatAppMonth(index + 1, Number(yearKey), 'short'),
    );
    const categories = [...monthLabels];
    const tooltipLabels: string[] = [];
    const consumptionKwh: (number | null)[] = [];

    for (let month = 1; month <= 12; month++) {
      const monthKey = `${yearKey}-${String(month).padStart(2, '0')}` as MonthKey;
      consumptionKwh.push(months[monthKey]?.consumptionSum ?? null);
      tooltipLabels.push(`${monthLabels[month - 1]} ${yearKey}`);
    }

    return createChartData(categories, consumptionKwh, fixedPriceCentsPerKwh, tooltipLabels);
  }
}

function getDayConsumption(response: ConsumptionResponse, dayKey: DayKey): number | null {
  const [yearPart, monthPart] = dayKey.split('-');
  const monthKey = `${yearPart}-${monthPart}` as MonthKey;
  return (
    response.consumptionByYears[yearPart as YearKey]?.consumptionByMonths[monthKey]
      ?.consumptionByDays[dayKey]?.consumptionSum ?? null
  );
}

function createChartData(
  categories: string[],
  consumptionKwh: (number | null)[],
  fixedPriceCentsPerKwh: number,
  tooltipLabels: string[] = categories,
): ConsumptionChartData {
  const cost = consumptionKwh.map((value) => calculateCost(value, fixedPriceCentsPerKwh));
  const totalConsumptionKwh = roundToTwoDecimals(
    consumptionKwh.reduce<number>((sum, value) => sum + (value ?? 0), 0),
  );

  return {
    categories,
    tooltipLabels,
    consumptionKwh,
    cost,
    totalConsumptionKwh,
    totalCost: calculateCost(totalConsumptionKwh, fixedPriceCentsPerKwh) ?? 0,
  };
}

function calculateCost(consumptionKwh: number | null, priceCentsPerKwh: number): number | null {
  if (consumptionKwh === null) return null;
  return roundToTwoDecimals((consumptionKwh * priceCentsPerKwh) / 100);
}

function roundToTwoDecimals(value: number): number {
  return Math.round((value + Number.EPSILON) * 100) / 100;
}

function getMondayOfIsoWeek(weekKey: WeekKey): Date {
  const [yearString, weekString] = weekKey.split('-W');
  const year = Number(yearString);
  const weekNumber = Number(weekString);
  const januaryFourth = new Date(Date.UTC(year, 0, 4));
  const weekdayFromMonday = (januaryFourth.getUTCDay() + 6) % 7;
  const monday = new Date(januaryFourth);
  monday.setUTCDate(januaryFourth.getUTCDate() - weekdayFromMonday + (weekNumber - 1) * 7);
  return monday;
}

function toDayKey(date: Date): DayKey {
  return `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}-${String(date.getUTCDate()).padStart(2, '0')}` as DayKey;
}

const WEEKDAY_LABELS = ['E', 'T', 'K', 'N', 'R', 'L', 'P'];
