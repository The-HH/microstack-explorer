export const APP_LOCALE = 'et-EE';
export const APP_TIME_ZONE = 'Europe/Tallinn';

type AppDateTimeOptions = Omit<Intl.DateTimeFormatOptions, 'timeZone'>;

export function appDateTimeFormatter(options: AppDateTimeOptions): Intl.DateTimeFormat {
  return new Intl.DateTimeFormat(APP_LOCALE, { ...options, timeZone: APP_TIME_ZONE });
}

export function formatAppMonth(
  month: number,
  year = 2020,
  style: 'long' | 'short' = 'long',
): string {
  return appDateTimeFormatter({ month: style }).format(new Date(Date.UTC(year, month - 1, 1)));
}

export function formatAppMonthYear(month: number, year: number): string {
  return appDateTimeFormatter({ month: 'long', year: 'numeric' }).format(
    new Date(Date.UTC(year, month - 1, 1)),
  );
}

export function formatAppDateKey(value: string): string {
  const [year, month, day] = value.split('-').map(Number);
  return appDateTimeFormatter({ dateStyle: 'medium' }).format(
    new Date(Date.UTC(year, month - 1, day)),
  );
}

export function formatAppShortDateRange(startValue: string, endValue: string): string {
  const [startYear, startMonth, startDay] = startValue.split('-').map(Number);
  const [endYear, endMonth, endDay] = endValue.split('-').map(Number);
  const shortDate = appDateTimeFormatter({ day: 'numeric', month: 'short' });
  const start = shortDate.format(new Date(Date.UTC(startYear, startMonth - 1, startDay)));
  const end = shortDate.format(new Date(Date.UTC(endYear, endMonth - 1, endDay)));
  return `${start} – ${end} ${endYear}`;
}

export function formatAppLocalDateTime(value: string): string {
  const [date, time = '00:00'] = value.split('T');
  const [year, month, day] = date.split('-').map(Number);
  const [hour, minute, second = '0'] = time.split(':');
  const localDateTime = new Date(
    Date.UTC(year, month - 1, day, Number(hour), Number(minute), Number(second.slice(0, 2))),
  );

  // API values are local date-times in APP_TIME_ZONE without an offset; UTC preserves their wall-clock fields.
  return new Intl.DateTimeFormat(APP_LOCALE, {
    dateStyle: 'medium',
    timeStyle: 'short',
    timeZone: 'UTC',
  }).format(localDateTime);
}
