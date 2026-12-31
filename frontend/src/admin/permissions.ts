import type { Permission, PermissionInfo } from './types'

/** Die Rechte nach Bereichen. `view`: was zum Ansehen genügt, leer, wenn der Bereich nur einzelne Rechte hat. */
export function rightsByArea(all: PermissionInfo[]) {
  const found = new Map<string, PermissionInfo[]>()
  for (const p of all) found.set(p.area, [...(found.get(p.area) ?? []), p])
  return [...found].map(([area, list]) => ({
    area, list, view: list.filter((p) => list.some((other) => other.needs === p.key)).map((p) => p.key),
  }))
}

/** Setzt oder nimmt ein Recht. Zum Ändern gehört das Ansehen: Es kommt mit dem Haken dazu und nimmt beim Entfernen das Ändern mit. */
export function switchRight(chosen: Permission[], all: PermissionInfo[], right: PermissionInfo, on: boolean): Permission[] {
  const others = chosen.filter((key) => key !== right.key)
  if (on) return [...new Set([...others, right.key, ...(right.needs ? [right.needs] : [])])]
  return others.filter((key) => all.find((p) => p.key === key)?.needs !== right.key)
}

/** Setzt einen ganzen Bereich auf genau diese Rechte. */
export const setArea = (chosen: Permission[], area: PermissionInfo[], keys: Permission[]): Permission[] =>
  [...chosen.filter((key) => !area.some((p) => p.key === key)), ...keys]
