export type YearKey = `${number}`;
export type MonthKey = `${number}-${number}`;
export type WeekKey = `${YearKey}-W${number}`;
export type DayKey = `${YearKey}-${number}-${number}`;
export type HourKey = `${number}`;

export interface MeasurementPointDto {
  id: number;
  eic: string;
  name: string;
  location: string;
}

interface ConsumptionPeriodBase {
  consumptionSum: number;
}

export interface YearConsumptionDto extends ConsumptionPeriodBase {
  consumptionByMonths: Partial<Record<MonthKey, MonthConsumptionDto>>;
}

export interface MonthConsumptionDto extends ConsumptionPeriodBase {
  consumptionByDays: Partial<Record<DayKey, DayConsumptionDto>>;
}

export interface DayConsumptionDto extends ConsumptionPeriodBase {
  /** Present for detailed day data; week summaries may include only the daily sum. */
  hourConsumptionIntervals?: Partial<Record<HourKey, number>>;
}

export type ConsumptionPeriodDto = YearConsumptionDto | MonthConsumptionDto | DayConsumptionDto;

export interface ConsumptionResponse {
  measurementPoint: MeasurementPointDto;
  startDate: DayKey;
  endDate: DayKey;
  consumptionByYears: Partial<Record<YearKey, YearConsumptionDto>>;
}
