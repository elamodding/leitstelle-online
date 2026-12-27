import { expect, test } from 'vitest'
import type { Vehicle } from '@/lib/types'
import { partnersOf } from '@/lib/vehicles'

const vehicle = (id: number, partnerId: number, reserve = false) =>
  ({ id, partnerId, reserve, status: 2, crew: 6, nextMissionIds: [], equipment: [], trainings: {} }) as unknown as Vehicle

test('eine gekoppelte Reserve fährt nicht von selbst mit', () => {
  expect(partnersOf([vehicle(1, 2)], [vehicle(2, 1)], 9).map((v) => v.id)).toEqual([2])
  expect(partnersOf([vehicle(1, 2)], [vehicle(2, 1, true)], 9)).toEqual([])
})
