import { describe, expect, it } from 'vitest';
import {
  APP_LOCALE,
  APP_TIME_ZONE,
  appDateTimeFormatter,
  formatAppDateKey,
  formatAppMonthYear,
} from '../../../../../../shared/date-time';
import {
  currentDayKey,
  currentHourInTallinn,
  createConsumptionTimeRange,
  earliestSelectableDay,
  firstSelectableWeekDay,
} from './consumption-time-range';

describe('Tallinn-based consumption time', () => {
  it('uses the shared Estonian locale and Tallinn time zone for date labels', () => {
    expect(appDateTimeFormatter({ dateStyle: 'medium' }).resolvedOptions()).toMatchObject({
      locale: APP_LOCALE,
      timeZone: APP_TIME_ZONE,
    });
    expect(formatAppDateKey('2025-01-02').toLowerCase()).toContain('jaan');
    expect(formatAppMonthYear(1, 2025).toLowerCase()).toContain('jaanuar');
  });

  it('uses Tallinn date and year for the selectable date boundary', () => {
    const instant = new Date('2026-12-31T22:30:00Z');

    expect(currentDayKey(instant)).toBe('2027-01-01');
    expect(earliestSelectableDay(instant)).toBe('2025-01-01');
  });

  it('uses Tallinn local hour during daylight saving time', () => {
    const instant = new Date('2026-06-15T22:30:00Z');

    expect(currentHourInTallinn(instant)).toBe(1);
  });

  it('keeps the first selectable week within the API boundary when switching to day view', () => {
    const now = new Date('2027-01-15T12:00:00Z');
    const minDay = earliestSelectableDay(now);
    const weekStart = firstSelectableWeekDay('2025-01-01', minDay);
    const weekRange = createConsumptionTimeRange('WEEK', weekStart, now);
    const dayRange = createConsumptionTimeRange('DAY', weekStart, now);
    const followingWeekStart = firstSelectableWeekDay('2025-01-08', minDay);

    expect(weekStart).toBe(minDay);
    expect(weekRange.startDate).toBe(minDay);
    expect(weekRange.endDate).toBe('2025-01-05');
    expect(dayRange.startDate).toBe(minDay);
    expect(dayRange.endDate).toBe(minDay);
    expect(followingWeekStart).toBe('2025-01-06');
  });
});
