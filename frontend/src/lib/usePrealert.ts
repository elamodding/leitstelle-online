import { ref } from 'vue'
import { useGame } from '@/game'
import { api } from './api'
import { canPrealert, isPrealerted } from './prealert'
import type { Vehicle } from './types'

/** Voralarm setzen und aufheben, gleich für Einsatz, Wache und einzelnes Fahrzeug. */
export function usePrealert() {
  const game = useGame()
  const prealerting = ref(false)

  async function send(vehicles: Vehicle[], on: boolean) {
    if (prealerting.value || !vehicles.length) return
    prealerting.value = true
    const changed = await game.attempt(() => api.prealert(vehicles.map((v) => v.id), on))
    changed?.forEach((data) => game.apply({ type: 'vehicle.status', at: '', data }))
    if (changed && on) game.toast(`${changed.length} ${changed.length === 1 ? 'Fahrzeug' : 'Fahrzeuge'} voralarmiert, höchstens ${game.limits.prealertMinutes} Minuten`, 'success')
    prealerting.value = false
  }

  return {
    prealerting,
    /** Alle davon, die jetzt voralarmiert werden können, leer bei abgeschaltetem Voralarm. */
    ready: (vehicles: Vehicle[]) => (game.limits.prealertMinutes > 0 ? vehicles.filter((v) => canPrealert(v, game.now)) : []),
    waiting: (vehicles: Vehicle[]) => vehicles.filter((v) => isPrealerted(v, game.now)),
    prealert: (vehicles: Vehicle[]) => send(vehicles, true),
    cancelPrealert: (vehicles: Vehicle[]) => send(vehicles, false),
  }
}
