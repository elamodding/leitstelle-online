import type { AaoItem, AaoPreset, TravelTime, Vehicle, VehicleRole, VehicleType } from './types'

export const matchesItem = (item: AaoItem, type: VehicleType | undefined) =>
  item.kind === 'type' ? type?.key === item.key : (type?.capabilities.roles?.includes(item.key) ?? false)

export function itemLabel(item: AaoItem, roles: VehicleRole[], types: VehicleType[]): string {
  if (item.kind === 'type') return types.find((t) => t.key === item.key)?.shortName ?? item.key
  const role = roles.find((r) => r.key === item.key)
  return (item.count === 1 ? role?.label : role?.labelPlural) ?? item.key
}

export const describePreset = (items: AaoItem[], roles: VehicleRole[], types: VehicleType[]) =>
  items.map((i) => `${i.count}× ${itemLabel(i, roles, types)}`).join(', ')

/**
 * Wählt zu einer Vorlage die Fahrzeuge mit der kürzesten Fahrzeit. Ein Fahrzeug zählt nur einmal, auch wenn es
 * mehrere Funktionen hat. Fehlt für eine Position ein Fahrzeug, rückt ein schon verplantes auf eine andere Position,
 * falls dort Ersatz bereitsteht. So bleibt nur offen, was der Fuhrpark wirklich nicht hergibt.
 */
export function chooseVehicles(
  preset: Pick<AaoPreset, 'items'>,
  candidates: Vehicle[],
  times: ReadonlyMap<number, TravelTime>,
  typeOf: (vehicle: Vehicle) => VehicleType | undefined,
): { vehicles: Vehicle[]; missing: AaoItem[] } {
  const seconds = (v: Vehicle) => times.get(v.id)?.seconds ?? 0
  const nearest = candidates.filter((v) => times.has(v.id)).sort((a, b) => seconds(a) - seconds(b) || a.id - b.id)
  const suitable = new Map(preset.items.map((item) => [item, nearest.filter((v) => matchesItem(item, typeOf(v)))]))
  const used = new Map<Vehicle, AaoItem>()

  function place(item: AaoItem, tried: Set<Vehicle>): boolean {
    const options = suitable.get(item) ?? []
    const free = options.find((v) => !used.has(v))
    if (free) {
      used.set(free, item)
      return true
    }
    for (const vehicle of options) {
      const other = used.get(vehicle)
      if (!other || other === item || tried.has(vehicle)) continue
      tried.add(vehicle)
      if (place(other, tried)) {
        used.set(vehicle, item)
        return true
      }
    }
    return false
  }

  const missing: AaoItem[] = []
  for (const item of preset.items) {
    let placed = 0
    while (placed < item.count && place(item, new Set())) placed++
    if (placed < item.count) missing.push({ ...item, count: item.count - placed })
  }
  return { vehicles: [...used.keys()], missing }
}

/** Schwarze oder weiße Schrift, je nachdem, was auf der Farbe besser lesbar ist. */
export function textOn(color: string): string {
  const channel = (start: number) => {
    const value = parseInt(color.slice(start, start + 2), 16) / 255
    return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4
  }
  const luminance = 0.2126 * channel(1) + 0.7152 * channel(3) + 0.0722 * channel(5)
  return luminance > 0.179 ? '#111' : '#fff'
}
