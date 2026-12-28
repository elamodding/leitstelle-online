import { expect, it } from 'vitest'
import { cents, euro, host, share } from '@/donation/goal'

it('füllt den Balken höchstens ganz', () => {
  expect(share({ title: 'Server', target: 80, received: 20 })).toBe(25)
  expect(share({ title: 'Server', target: 80, received: 200 })).toBe(100)
  expect(share({ title: 'Server', target: 0, received: 5 })).toBe(0)
})

it('zeigt vor dem Klick, wohin er führt', () => {
  expect(host('https://www.paypal.me/beispiel?x=1')).toBe('paypal.me')
})

it('versteht Beträge, wie sie jemand tippt', () => {
  expect(['5', '12,50', '12.5', '1.000', '1.000,50', ' 7 € '].map(cents)).toEqual([500, 1250, 1250, 100_000, 100_050, 700])
  expect(['', 'fünf', '-5', '1,234', '5,', '1e3'].map(cents)).toEqual(Array(6).fill(undefined))
  expect([500, 1250, 100_000].map(euro)).toEqual(['5 €', '12,50 €', '1.000 €'])
})
