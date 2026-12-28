import { expect, it } from 'vitest'
import { host, share } from '@/donation/goal'

it('füllt den Balken höchstens ganz', () => {
  expect(share({ title: 'Server', target: 80, received: 20 })).toBe(25)
  expect(share({ title: 'Server', target: 80, received: 200 })).toBe(100)
  expect(share({ title: 'Server', target: 0, received: 5 })).toBe(0)
})

it('zeigt vor dem Klick, wohin er führt', () => {
  expect(host('https://www.paypal.me/beispiel?x=1')).toBe('paypal.me')
})
