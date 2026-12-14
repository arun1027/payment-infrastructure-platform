import { describe, expect, it } from 'vitest'
import { formatMoney, parseToCents } from './money'

describe('parseToCents', () => {
  it('parses whole and decimal amounts', () => {
    expect(parseToCents('25')).toBe(2500)
    expect(parseToCents('25.5')).toBe(2550)
    expect(parseToCents('25.05')).toBe(2505)
    expect(parseToCents(' 0.99 ')).toBe(99)
  })

  it('avoids floating point drift', () => {
    expect(parseToCents('0.1')).toBe(10)
    expect(parseToCents('19.99')).toBe(1999)
    expect(parseToCents('1000000.01')).toBe(100000001)
  })

  it('rejects invalid input', () => {
    for (const bad of ['', 'abc', '-5', '1.234', '1.', '.5', '1,000', '1e3'])
      expect(parseToCents(bad), bad).toBeNull()
  })
})

describe('formatMoney', () => {
  it('formats cents as currency', () => {
    expect(formatMoney(1250, 'USD')).toBe('$12.50')
    expect(formatMoney(0, 'USD')).toBe('$0.00')
    expect(formatMoney(100000001, 'USD')).toBe('$1,000,000.01')
  })
})
