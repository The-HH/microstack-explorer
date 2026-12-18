import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map, of, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ConsumptionResponse, DayKey, MonthKey, YearKey } from './consumption.models';

interface CachedConsumption {
  coveredFrom: DayKey;
  coveredThrough: DayKey;
  response: ConsumptionResponse;
}

@Injectable({ providedIn: 'root' })
export class ConsumptionDataCache {
  private readonly http = inject(HttpClient);
  private readonly cache = new Map<string, CachedConsumption>();

  get(
    eic: string,
    accessToken: string,
    requestedStart: DayKey,
    requestedEnd: DayKey,
    today: DayKey,
  ): Observable<ConsumptionResponse> {
    const cached = this.cache.get(eic);
    if (cached && cached.coveredFrom <= requestedStart && cached.coveredThrough >= requestedEnd) {
      return of(this.forRequestedRange(cached, requestedStart, requestedEnd));
    }

    const monthStart = `${today.slice(0, 7)}-01` as DayKey;
    const requestedYearStart = `${requestedStart.slice(0, 4)}-01-01` as DayKey;
    const requestStart = cached
      ? cached.coveredFrom < requestedYearStart
        ? cached.coveredFrom
        : requestedYearStart
      : requestedStart >= monthStart
        ? monthStart
        : requestedYearStart;
    const params = new HttpParams().set('eic', eic).set('start', requestStart).set('end', today);

    return this.http
      .get<ConsumptionResponse>(`${environment.electricityApiBaseUrl}/electricity/consumption`, {
        params,
        headers: { Authorization: `Bearer ${accessToken}` },
      })
      .pipe(
        map((response) => this.merge(cached, response, requestStart, today)),
        tap((updated) => this.cache.set(eic, updated)),
        map((updated) => this.forRequestedRange(updated, requestedStart, requestedEnd)),
      );
  }

  private forRequestedRange(
    cached: CachedConsumption,
    startDate: DayKey,
    endDate: DayKey,
  ): ConsumptionResponse {
    return { ...cached.response, startDate, endDate };
  }

  private merge(
    cached: CachedConsumption | undefined,
    incoming: ConsumptionResponse,
    requestStart: DayKey,
    today: DayKey,
  ): CachedConsumption {
    const years = { ...cached?.response.consumptionByYears };

    for (const year of Object.keys(incoming.consumptionByYears) as YearKey[]) {
      const incomingYear = incoming.consumptionByYears[year];
      if (!incomingYear) continue;
      const months = { ...years[year]?.consumptionByMonths };

      for (const month of Object.keys(incomingYear.consumptionByMonths) as MonthKey[]) {
        const incomingMonth = incomingYear.consumptionByMonths[month];
        if (!incomingMonth) continue;
        months[month] = {
          ...incomingMonth,
          consumptionByDays: {
            ...months[month]?.consumptionByDays,
            ...incomingMonth.consumptionByDays,
          },
        };
      }

      years[year] = { ...incomingYear, consumptionByMonths: months };
    }

    const coveredFrom =
      cached && cached.coveredFrom < requestStart ? cached.coveredFrom : requestStart;
    return {
      coveredFrom,
      coveredThrough: today,
      response: {
        measurementPoint: incoming.measurementPoint,
        startDate: coveredFrom,
        endDate: today,
        consumptionByYears: years,
      },
    };
  }
}
