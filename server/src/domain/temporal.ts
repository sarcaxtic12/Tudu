/**
 * Tri-partite temporal helpers (UTC epoch ms, IANA timezone, logical YYYY-MM-DD date).
 * Bitmask convention for active_days_mask:
 *   bit 0 = Sunday (1)
 *   bit 1 = Monday (2)
 *   bit 2 = Tuesday (4)
 *   bit 3 = Wednesday (8)
 *   bit 4 = Thursday (16)
 *   bit 5 = Friday (32)
 *   bit 6 = Saturday (64)
 */
export const ACTIVE_DAYS_MON_FRI = 0b0111110; // 62
export const ACTIVE_DAYS_ALL = 0b1111111; // 127

export interface LocalClockParts {
  readonly year: number;
  readonly month: number;
  readonly day: number;
  readonly hour: number;
  readonly minute: number;
}

export function getLocalClockParts(epochMs: number, tzIana: string): LocalClockParts {
  const safeTz = tzIana && tzIana.trim().length > 0 ? tzIana : 'America/Toronto';
  let formatter: Intl.DateTimeFormat;
  try {
    formatter = new Intl.DateTimeFormat('en-CA', {
      timeZone: safeTz,
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
  } catch {
    formatter = new Intl.DateTimeFormat('en-CA', {
      timeZone: 'America/Toronto',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    });
  }

  const parts = formatter.formatToParts(new Date(epochMs));
  const lookup = (type: string): number => {
    const found = parts.find((p) => p.type === type)?.value ?? '0';
    return Number.parseInt(found, 10);
  };

  return {
    year: lookup('year'),
    month: lookup('month'),
    day: lookup('day'),
    hour: lookup('hour') % 24,
    minute: lookup('minute'),
  };
}

export function formatIsoDate(year: number, month: number, day: number): string {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

export function addDays(isoDate: string, deltaDays: number): string {
  const [yStr, mStr, dStr] = isoDate.split('-');
  const dt = new Date(
    Date.UTC(Number.parseInt(yStr ?? '1970', 10), Number.parseInt(mStr ?? '1', 10) - 1, Number.parseInt(dStr ?? '1', 10)),
  );
  dt.setUTCDate(dt.getUTCDate() + deltaDays);
  return formatIsoDate(dt.getUTCFullYear(), dt.getUTCMonth() + 1, dt.getUTCDate());
}

/**
 * Computes the logical YYYY-MM-DD date in tzIana using cutoffHour (default 04:00).
 * Events occurring before cutoffHour belong to the previous calendar day.
 */
export function computeLogicalDate(epochMs: number, tzIana: string, cutoffHour = 4): string {
  const parts = getLocalClockParts(epochMs, tzIana);
  const calendarDate = formatIsoDate(parts.year, parts.month, parts.day);
  if (parts.hour < cutoffHour) {
    return addDays(calendarDate, -1);
  }
  return calendarDate;
}

export function daysInMonth(monthKey: string): string[] {
  const match = /^(\d{4})-(\d{2})$/.exec(monthKey);
  if (!match) {
    throw new Error(`Invalid month key: ${monthKey}`);
  }
  const year = Number.parseInt(match[1] ?? '1970', 10);
  const month = Number.parseInt(match[2] ?? '1', 10);
  if (month < 1 || month > 12) {
    throw new Error(`Invalid month number in key: ${monthKey}`);
  }
  const count = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const result: string[] = [];
  for (let day = 1; day <= count; day += 1) {
    result.push(formatIsoDate(year, month, day));
  }
  return result;
}

export function dayOfWeekIndex(isoDate: string): number {
  const [yStr, mStr, dStr] = isoDate.split('-');
  const dt = new Date(
    Date.UTC(Number.parseInt(yStr ?? '1970', 10), Number.parseInt(mStr ?? '1', 10) - 1, Number.parseInt(dStr ?? '1', 10)),
  );
  return dt.getUTCDay(); // 0 = Sun ... 6 = Sat
}

export function isDayActive(isoDate: string, activeDaysMask: number): boolean {
  const bit = 1 << dayOfWeekIndex(isoDate);
  return (activeDaysMask & bit) !== 0;
}

export function previousMonths(monthKey: string, count: number): string[] {
  const match = /^(\d{4})-(\d{2})$/.exec(monthKey);
  if (!match) {
    throw new Error(`Invalid month key: ${monthKey}`);
  }
  let year = Number.parseInt(match[1] ?? '1970', 10);
  let month = Number.parseInt(match[2] ?? '1', 10);
  const months: string[] = [];
  for (let i = 0; i < count; i += 1) {
    months.unshift(`${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}`);
    month -= 1;
    if (month === 0) {
      month = 12;
      year -= 1;
    }
  }
  return months;
}
