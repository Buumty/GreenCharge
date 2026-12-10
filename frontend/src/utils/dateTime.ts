const london = 'Europe/London'
const millisecondsPerHour = 60 * 60 * 1000
const millisecondsPerDay = 24 * millisecondsPerHour
export const halfHour = millisecondsPerHour / 2

const londonDateFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: london, year: 'numeric', month: '2-digit', day: '2-digit',
})
const londonOffsetFormat = new Intl.DateTimeFormat('en-GB', {
  timeZone: london, timeZoneName: 'longOffset',
})
const londonClock = new Intl.DateTimeFormat('en-GB', {
  timeZone: london, hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZoneName: 'shortOffset',
})
const londonDateTime = new Intl.DateTimeFormat('en-GB', {
  timeZone: london, day: 'numeric', month: 'short', year: 'numeric',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZoneName: 'shortOffset',
})

function utcCalendarDate(date: string): Date | undefined {
  const parts = /^(\d{4,6})-(\d{2})-(\d{2})$/.exec(date)
  if (!parts) return undefined

  const [, yearText, monthText, dayText] = parts
  const year = Number(yearText)
  const month = Number(monthText)
  const day = Number(dayText)
  if (year < 1) return undefined

  const result = new Date(0)
  result.setUTCFullYear(year, month - 1, day)
  return result.getUTCFullYear() === year && result.getUTCMonth() === month - 1
    && result.getUTCDate() === day ? result : undefined
}

function londonOffset(instant: number): number {
  const name = londonOffsetFormat.formatToParts(instant).find((part) => part.type === 'timeZoneName')?.value
  if (name === 'GMT') return 0

  const offset = /^GMT([+-])(\d{2}):(\d{2})(?::(\d{2}))?$/.exec(name ?? '')
  if (!offset) throw new RangeError('Could not determine the London time offset.')

  const [, sign, hours, minutes, seconds = '0'] = offset
  return (sign === '-' ? -1 : 1) * (Number(hours) * 3600 + Number(minutes) * 60 + Number(seconds)) * 1000
}

function londonMidnight(utcDate: number): number {
  const candidate = utcDate - londonOffset(utcDate)
  return utcDate - londonOffset(candidate)
}

export function getLondonDate(instant: number): string {
  const parts = londonDateFormat.formatToParts(instant)
  const year = parts.find((part) => part.type === 'year')!.value.padStart(4, '0')
  const month = parts.find((part) => part.type === 'month')!.value
  const day = parts.find((part) => part.type === 'day')!.value
  return `${year}-${month}-${day}`
}

export function shiftCalendarDate(date: string, days: number): string | undefined {
  const calendar = utcCalendarDate(date)
  if (!calendar) return undefined

  const shifted = new Date(calendar.getTime() + days * millisecondsPerDay)
  if (!Number.isFinite(shifted.getTime()) || shifted.getUTCFullYear() < 1) return undefined
  return shifted.toISOString().split('T')[0].replace(/^\+0*/, '')
}

export function getLondonDay(date: string): { start: number; end: number } | undefined {
  const calendar = utcCalendarDate(date)
  if (!calendar) return undefined

  const utcDate = calendar.getTime()
  const nextUtcDate = utcDate + millisecondsPerDay
  if (!Number.isFinite(new Date(addHours(nextUtcDate, 6)).getTime())) return undefined

  return { start: londonMidnight(utcDate), end: londonMidnight(nextUtcDate) }
}

export function addHours(instant: number, hours: number): number {
  return instant + hours * millisecondsPerHour
}

export function isPast(instant: number): boolean {
  return instant < Date.now()
}

export function formatLondonClock(instant: number): string {
  return londonClock.format(instant)
}

export function formatLondonDateTime(instant: number): string {
  return londonDateTime.format(instant)
}

export function parsePreciseInstant(value: string): bigint | undefined {
  const parts = /^(\+?\d{4,6}-\d{2}-\d{2})(T(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.(\d{1,9}))?)?(?:Z|[+-](?:[01]\d|2[0-3]):[0-5]\d))$/.exec(value)
  if (!parts) return undefined

  const [, date, time, fraction = ''] = parts
  const calendar = utcCalendarDate(date.replace(/^\+/, ''))
  if (!calendar) return undefined

  const milliseconds = Date.parse(calendar.toISOString().split('T')[0] + time)
  if (!Number.isFinite(milliseconds)) return undefined

  return instantNanoseconds(milliseconds) + BigInt(fraction.padEnd(9, '0').slice(3))
}

export function instantNanoseconds(milliseconds: number): bigint {
  return BigInt(milliseconds) * 1_000_000n
}
