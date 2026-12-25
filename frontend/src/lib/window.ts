import type { ComputedRef, InjectionKey } from 'vue'
import type { WindowKey } from './types'

/** Verbindet die Titelzeile eines Fensters mit seinem Platz auf dem Bildschirm. */
export interface Frame {
  name: WindowKey
  collapsed: ComputedRef<boolean>
  /** Neues, das im eingeklappten Fenster wartet. */
  badge: ComputedRef<number>
}
export const FRAME: InjectionKey<Frame> = Symbol('frame')
