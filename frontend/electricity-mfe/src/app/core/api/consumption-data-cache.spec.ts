import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { ConsumptionResponse, DayKey } from './consumption.models';
import { ConsumptionDataCache } from './consumption-data-cache';

describe('ConsumptionDataCache', () => {
  let cache: ConsumptionDataCache;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    cache = TestBed.inject(ConsumptionDataCache);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('starts with the current month, reuses covered dates, and keeps EIC caches separate', () => {
    const today = '2026-11-18' as DayKey;
    cache.get('EIC-1', 'token', today, today, today).subscribe();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(today));

    cache.get('EIC-1', 'token', '2026-11-03' as DayKey, '2026-11-10' as DayKey, today).subscribe();
    http.expectNone((request) => request.url.endsWith('/electricity/consumption'));

    cache.get('EIC-2', 'token', today, today, today).subscribe();
    const secondEicRequest = http.expectOne((request) =>
      request.url.endsWith('/electricity/consumption'),
    );
    expect(secondEicRequest.request.params.get('eic')).toBe('EIC-2');
    expect(secondEicRequest.request.params.get('start')).toBe('2026-11-01');
    expect(secondEicRequest.request.params.get('end')).toBe(today);
    secondEicRequest.flush(responseWithDay(today));
  });

  it('extends older requests to the year start and reuses the expanded cache', () => {
    const today = '2026-11-18' as DayKey;
    cache.get('EIC-1', 'token', today, today, today).subscribe();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(today));

    const earlierDate = '2025-06-05' as DayKey;
    cache.get('EIC-1', 'token', earlierDate, earlierDate, today).subscribe();
    const earlierRequest = http.expectOne((request) =>
      request.url.endsWith('/electricity/consumption'),
    );
    expect(earlierRequest.request.params.get('start')).toBe('2025-01-01');
    expect(earlierRequest.request.params.get('end')).toBe(today);
    earlierRequest.flush(responseWithDay(earlierDate));

    const earliest = '2024-01-01' as DayKey;
    let history: ConsumptionResponse | undefined;
    cache.get('EIC-1', 'token', earliest, today, today).subscribe((response) => {
      history = response;
    });
    const historyRequest = http.expectOne((request) =>
      request.url.endsWith('/electricity/consumption'),
    );
    expect(historyRequest.request.params.get('start')).toBe(earliest);
    expect(historyRequest.request.params.get('end')).toBe(today);
    historyRequest.flush(responseWithDay(earliest));

    expect(history?.startDate).toBe(earliest);
    expect(Object.keys(history?.consumptionByYears ?? {}).sort()).toEqual(['2024', '2025', '2026']);
    let cachedHistory: ConsumptionResponse | undefined;
    cache
      .get('EIC-1', 'token', earlierDate, earlierDate, today)
      .subscribe((response) => (cachedHistory = response));
    http.expectNone((request) => request.url.endsWith('/electricity/consumption'));
    expect(Object.keys(cachedHistory?.consumptionByYears ?? {}).sort()).toEqual([
      '2024',
      '2025',
      '2026',
    ]);
  });
});

function responseWithDay(day: DayKey): ConsumptionResponse {
  const [year, month] = day.split('-');
  const monthKey = `${year}-${month}`;
  return {
    measurementPoint: { id: 1, eic: 'EIC-1', name: 'Test', location: 'Test' },
    startDate: day,
    endDate: day,
    consumptionByYears: {
      [year]: {
        consumptionSum: 1,
        consumptionByMonths: {
          [monthKey]: {
            consumptionSum: 1,
            consumptionByDays: {
              [day]: { consumptionSum: 1, hourConsumptionIntervals: { '01': 1 } },
            },
          },
        },
      },
    },
  };
}
