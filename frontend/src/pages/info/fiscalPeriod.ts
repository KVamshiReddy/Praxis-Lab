/** "FY ended 2026-09-26, filed 2026-11-03" gives "FY ended 2026-09-26": the period, without the filing date. */
export function fiscalPeriod(period: string | null): string {
  if (!period) return 'Not given'
  return period.split(',')[0].trim()
}
