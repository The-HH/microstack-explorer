import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { formatAppDateKey, formatAppShortDateRange } from '../../../../shared/date-time';
import { ConsumptionResponse } from '../core/api/consumption.models';
import {
  currentDayKey,
  createConsumptionTimeRange,
  earliestSelectableDay,
} from '../features/consumption/time-range-selector/consumption-time-range';
import { ConsumptionDashboard } from './consumption-dashboard';

describe('ConsumptionDashboard', () => {
  let fixture: ComponentFixture<ConsumptionDashboard>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ConsumptionDashboard],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ConsumptionDashboard);
    fixture.componentRef.setInput('eic', '38ZEE-8472916K-Z');
    fixture.componentRef.setInput('accessToken', 'test-token');
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('lets the user change EIC from the measurement point heading', () => {
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush({
        measurementPoint: {
          id: 1,
          eic: '38ZEE-8472916K-Z',
          name: 'Demo',
          location: 'Test',
        },
        startDate: currentDayKey(),
        endDate: currentDayKey(),
        consumptionByYears: {},
      });
    fixture.componentRef.setInput('eics', ['38ZEE-8472916K-Z', 'EIC-DEMO-002']);
    fixture.detectChanges();

    const select = fixture.nativeElement.querySelector(
      '.measurement-heading select',
    ) as HTMLSelectElement;
    expect(select).toBeTruthy();
    expect(fixture.nativeElement.querySelector('.point-select')).toBeNull();

    let selectedEic = '';
    fixture.componentInstance.eicChange.subscribe((eic) => (selectedEic = eic));
    select.value = 'EIC-DEMO-002';
    select.dispatchEvent(new Event('change'));

    expect(selectedEic).toBe('EIC-DEMO-002');
  });

  it('shows an EIC-specific message when its measurement point is unavailable', () => {
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush({}, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'Selle EIC kohta ei leitud mõõtepunkti või tarbimisandmeid.',
    );
    expect(fixture.nativeElement.querySelector('.download-button')).toBeNull();
  });

  it('shows an empty state when the selected period has no consumption data', () => {
    const today = currentDayKey();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush({
        measurementPoint: {
          id: 1,
          eic: '38ZEE-8472916K-Z',
          name: 'Demo',
          location: 'Test',
        },
        startDate: today,
        endDate: today,
        consumptionByYears: {},
      });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="status"]')?.textContent).toContain(
      'Valitud perioodi kohta tarbimisandmeid ei leitud',
    );
    expect(fixture.nativeElement.querySelector('.chart-card')).toBeNull();
  });

  it('shows a service error and hides download controls when consumption loading fails', () => {
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush({}, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain(
      'Elektriandmete teenusega ei saadud',
    );
    expect(fixture.nativeElement.querySelector('.download-button')).toBeNull();
  });

  it('downloads the permitted history as a CSV with two-decimal consumption values', async () => {
    const today = currentDayKey();
    const earliestDay = earliestSelectableDay();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(today));
    fixture.detectChanges();

    let downloadBlob: Blob | undefined;
    let downloadName = '';
    vi.stubGlobal('URL', {
      createObjectURL: (blob: Blob) => {
        downloadBlob = blob;
        return 'blob:history';
      },
      revokeObjectURL: () => undefined,
    });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      downloadName = this.download;
    });

    (fixture.nativeElement.querySelector('.download-button') as HTMLButtonElement).click();
    const historyRequest = http.expectOne((request) =>
      request.url.endsWith('/electricity/consumption'),
    );
    expect(historyRequest.request.params.get('start')).toBe(earliestDay);
    expect(historyRequest.request.params.get('end')).toBe(today);
    historyRequest.flush(responseWithDay(today));

    expect(downloadName).toBe(`consumption-history-${earliestDay}-${today}.csv`);
    expect(downloadBlob).toBeInstanceOf(Blob);
    const csv = await downloadBlob!.text();
    expect(csv).toContain(`${today},4.00,`);
    expect(csv.endsWith(',4.00')).toBe(true);
  });

  it('shows daily consumption to three decimals in the data table and two elsewhere', () => {
    const today = currentDayKey();
    const [year, month] = today.split('-');
    const monthKey = `${year}-${month}`;
    const firstDay = `${monthKey}-01`;
    const secondDay = `${monthKey}-02`;
    const response: ConsumptionResponse = {
      measurementPoint: { id: 1, eic: '38ZEE-8472916K-Z', name: 'Demo', location: 'Test' },
      startDate: firstDay as ConsumptionResponse['startDate'],
      endDate: today,
      consumptionByYears: {
        [year]: {
          consumptionSum: 0.01,
          consumptionByMonths: {
            [monthKey]: {
              consumptionSum: 0.01,
              consumptionByDays: {
                [firstDay]: { consumptionSum: 0.005, hourConsumptionIntervals: { '01': 0.005 } },
                [secondDay]: { consumptionSum: 0.005, hourConsumptionIntervals: { '01': 0.005 } },
              },
            },
          },
        },
      },
    };
    http.expectOne((request) => request.url.endsWith('/electricity/consumption')).flush(response);
    fixture.detectChanges();

    const monthButton = Array.from(
      fixture.nativeElement.querySelectorAll('.segments button') as NodeListOf<HTMLButtonElement>,
    ).find((button) => button.textContent?.trim() === 'Kuu') as HTMLButtonElement;
    monthButton.click();
    fixture.detectChanges();

    const rows = Array.from(
      fixture.nativeElement.querySelectorAll(
        '.chart-data-details tbody tr',
      ) as NodeListOf<HTMLTableRowElement>,
    );
    const rowFor = (date: string) =>
      rows.find((row) => row.querySelector('th')?.textContent?.trim() === formatAppDateKey(date));
    expect(rowFor(firstDay)?.querySelectorAll('td')[0].textContent?.trim()).toBe('0.005');
    expect(rowFor(secondDay)?.querySelectorAll('td')[0].textContent?.trim()).toBe('0.005');
    expect(fixture.nativeElement.querySelector('.consumption-card strong')?.textContent).toContain(
      '0.01 kWh',
    );
  });

  it('uses a compact date range for the selected week', () => {
    const today = currentDayKey();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(today));
    fixture.detectChanges();

    const weekButton = Array.from(
      fixture.nativeElement.querySelectorAll('.segments button') as NodeListOf<HTMLButtonElement>,
    ).find((button) => button.textContent?.trim() === 'Nädal') as HTMLButtonElement;
    weekButton.click();
    fixture.detectChanges();
    const week = createConsumptionTimeRange('WEEK', today);
    http.expectNone(
      (request) => request.params.get('start') === `${week.startDate.slice(0, 4)}-01-01`,
    );
    fixture.detectChanges();

    const label = fixture.nativeElement
      .querySelector('.date-trigger')
      ?.textContent.replace(/\s+/g, ' ')
      .trim();
    const shortRange = formatAppShortDateRange(week.startDate, week.endDate);
    expect(label).toContain('–');
    expect(label?.length).toBeLessThan(30);
    expect(label).toContain(shortRange);
    expect(fixture.nativeElement.querySelector('.chart-heading p')?.textContent).toContain(
      shortRange,
    );
  });

  it('shows the year once in a compact week range across the year boundary', () => {
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(currentDayKey()));

    expect(formatAppShortDateRange('2024-12-30', '2025-01-05')).toBe('30. dets – 5. jaan 2025');
  });

  it('preserves the data table open state when the selected period changes', () => {
    const today = currentDayKey();
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(responseWithDay(today));
    fixture.detectChanges();

    const details = fixture.nativeElement.querySelector(
      '.chart-data-details',
    ) as HTMLDetailsElement;
    details.open = true;
    details.dispatchEvent(new Event('toggle'));
    fixture.detectChanges();

    const weekButton = Array.from(
      fixture.nativeElement.querySelectorAll('.segments button') as NodeListOf<HTMLButtonElement>,
    ).find((button) => button.textContent?.trim() === 'Nädal') as HTMLButtonElement;
    weekButton.click();
    fixture.detectChanges();
    const week = createConsumptionTimeRange('WEEK', today);
    http.expectNone(
      (request) => request.params.get('start') === `${week.startDate.slice(0, 4)}-01-01`,
    );
    fixture.detectChanges();

    const updatedDetails = fixture.nativeElement.querySelector(
      '.chart-data-details',
    ) as HTMLDetailsElement;
    expect(updatedDetails.open).toBe(true);

    updatedDetails.open = false;
    updatedDetails.dispatchEvent(new Event('toggle'));
    fixture.detectChanges();
    (
      fixture.nativeElement.querySelector('[aria-label="Eelmine periood"]') as HTMLButtonElement
    ).click();
    fixture.detectChanges();
    http.expectNone((request) => request.url.endsWith('/electricity/consumption'));
    fixture.detectChanges();

    expect(
      (fixture.nativeElement.querySelector('.chart-data-details') as HTMLDetailsElement).open,
    ).toBe(false);
  });

  it('keeps chart values in kWh while showing a monthly summary in MWh and tooltip cost', () => {
    const today = currentDayKey();
    const emptyResponse: ConsumptionResponse = {
      measurementPoint: { id: 1, eic: '38ZEE-8472916K-Z', name: 'Demo', location: 'Test' },
      startDate: today,
      endDate: today,
      consumptionByYears: {},
    };
    http
      .expectOne((request) => request.url.endsWith('/electricity/consumption'))
      .flush(emptyResponse);
    fixture.detectChanges();

    const periodButtons = Array.from(
      fixture.nativeElement.querySelectorAll('.segments button'),
    ) as HTMLButtonElement[];
    periodButtons.find((button) => button.textContent?.trim() === 'Kuu')?.click();
    fixture.detectChanges();

    const [currentYear, currentMonthNumber] = today.split('-').map(Number);
    const currentMonthStart = new Date(Date.UTC(currentYear, currentMonthNumber - 1, 1));
    const currentMonthKey = `${currentYear}-${String(currentMonthNumber).padStart(2, '0')}-01`;
    http.expectNone((request) => request.params.get('start') === currentMonthKey);
    fixture.detectChanges();

    (
      fixture.nativeElement.querySelector(
        '.period-navigation .arrow[aria-label="Eelmine periood"]',
      ) as HTMLButtonElement
    ).click();
    fixture.detectChanges();

    const previousMonth = new Date(Date.UTC(currentYear, currentMonthNumber - 2, 1));
    const year = String(previousMonth.getUTCFullYear());
    const month = `${year}-${String(previousMonth.getUTCMonth() + 1).padStart(2, '0')}`;
    const startDate = `${month}-01`;
    const requestedStart = `${year}-01-01`;
    const dayTotals = Object.fromEntries(
      [1, 2, 3].map((day) => [
        `${month}-${String(day).padStart(2, '0')}`,
        { consumptionSum: 600, hourConsumptionIntervals: {} },
      ]),
    );
    const monthlyResponse = {
      measurementPoint: emptyResponse.measurementPoint,
      startDate,
      endDate: `${month}-${String(
        new Date(
          Date.UTC(previousMonth.getUTCFullYear(), previousMonth.getUTCMonth() + 1, 0),
        ).getUTCDate(),
      ).padStart(2, '0')}`,
      consumptionByYears: {
        [year]: {
          consumptionSum: 1800,
          consumptionByMonths: {
            [month]: { consumptionSum: 1800, consumptionByDays: dayTotals },
          },
        },
      },
    } as ConsumptionResponse;
    http
      .expectOne((request) => request.params.get('start') === requestedStart)
      .flush(monthlyResponse);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.axis-units')?.textContent).toContain(
      'Tarbimine (kWh)',
    );
    expect(fixture.nativeElement.querySelector('.consumption-card strong')?.textContent).toContain(
      '1.80 MWh',
    );

    const firstChartPoint = fixture.nativeElement.querySelector('.chart-hit-area') as SVGElement;
    firstChartPoint.dispatchEvent(new MouseEvent('mouseenter', { bubbles: true }));
    fixture.detectChanges();
    const tooltip = fixture.nativeElement.querySelector('.chart-tooltip')?.textContent ?? '';
    expect(tooltip).toContain('600.00');
    expect(tooltip).toContain('270.00');
  });
});

function responseWithDay(day: string): ConsumptionResponse {
  const [year, month] = day.split('-');
  const monthKey = `${year}-${month}`;
  return {
    measurementPoint: { id: 1, eic: '38ZEE-8472916K-Z', name: 'Demo', location: 'Test' },
    startDate: day as ConsumptionResponse['startDate'],
    endDate: day as ConsumptionResponse['endDate'],
    consumptionByYears: {
      [year]: {
        consumptionSum: 4,
        consumptionByMonths: {
          [monthKey]: {
            consumptionSum: 4,
            consumptionByDays: {
              [day]: { consumptionSum: 4, hourConsumptionIntervals: { '01': 4 } },
            },
          },
        },
      },
    },
  };
}
