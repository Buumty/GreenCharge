const dateFormat = new Intl.DateTimeFormat('en-GB', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  timeZone: 'UTC',
})
const percentageFormat = new Intl.NumberFormat('en-GB', { maximumFractionDigits: 2 })

function atUtcMidnight(date: string): Date {
  return new Date(`${date}T00:00:00Z`)
}

export function isCalendarDate(date: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return false

  const calendarDate = atUtcMidnight(date)
  return Number.isFinite(calendarDate.getTime()) && calendarDate.toISOString().slice(0, 10) === date
}

export function formatForecastDate(date: string): string {
  return dateFormat.format(atUtcMidnight(date))
}

export function formatPercentage(value: number): string {
  return `${percentageFormat.format(value)}%`
}

export function isChartPercentage(value: number): boolean {
  return value >= 0 && value <= 100
}
