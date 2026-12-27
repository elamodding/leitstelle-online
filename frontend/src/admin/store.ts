import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { ApiError } from '@/lib/api'
import { adminApi } from './api'
import type { MissionChoices } from '@/lib/missionChoices'
import type { EquipmentType } from '@/lib/types'
import { PAGES, type Hit, type PageKey } from './pages'
import type { AdminSession, Choices, Permission, Role } from './types'

export type { PageKey } from './pages'

/** Zerlegt `/admin/spieler/12` in Seite und Rest. */
export function parsePath(path: string): { page?: PageKey; id?: string } {
  const [, , page, ...rest] = path.split('/')
  const known = PAGES.find((p) => p.key === page)
  return { page: known?.key, id: rest.length && rest[0] ? decodeURIComponent(rest.join('/')) : undefined }
}

const VISITED = 'admin.visited'
const MAX_VISITED = 8
function readVisited(): Hit[] {
  try {
    return JSON.parse(sessionStorage.getItem(VISITED) ?? '[]')
  } catch {
    return []
  }
}

const pathOf = (page?: PageKey, id?: string | number) => `/admin/${page ?? ''}${id === undefined ? '' : `/${id}`}`

/** Sitzung, Navigation und Kataloge des Admin-Bereichs. */
export const useAdmin = defineStore('admin', () => {
  const game = useGame()
  const phase = ref<'loading' | 'login' | 'factor' | 'ready' | 'denied' | 'offline'>('loading')
  const session = ref<AdminSession>()
  const choices = ref<Choices>()
  const page = ref<PageKey>()
  /** Nummer oder Schlüssel des geöffneten Eintrags. */
  const id = ref<string>()

  const can = (permission: Permission) => session.value?.permissions.includes(permission) ?? false
  const isOwner = computed(() => session.value?.role === 'OWNER')
  const roles = computed(() => session.value?.staffRanks ?? [])
  /** Name eines Teamrangs, wie ihn der Owner festgelegt hat. */
  const roleName = (role: Role) => (role === 'PLAYER' ? 'Spieler' : roles.value.find((r) => r.role === role)?.name ?? role)
  const ranks = computed(() => session.value?.ranks ?? [])
  const rankName = (id?: number) => ranks.value.find((r) => r.id === id)?.name ?? '–'
  /** „ab Disponent“, „Neuling bis Disponent“ oder „alle“. */
  function rankSpan(from?: number, to?: number) {
    if (from && to) return from === to ? rankName(from) : `${rankName(from)} bis ${rankName(to)}`
    return from ? `ab ${rankName(from)}` : to ? `bis ${rankName(to)}` : 'alle'
  }
  /** Nach Änderungen an Rängen, damit alle Seiten die neuen Namen zeigen. */
  function patch(change: Partial<AdminSession>) {
    if (session.value) session.value = { ...session.value, ...change }
  }
  /** Offene Änderungen. `inside`: Dieser Eintrag und alles darunter ist ohne Nachfrage erreichbar, leer = die ganze Seite. */
  const unsaved = ref<boolean | { inside?: string }>(false)
  /** Zuletzt geöffnete Akten für die Suche, nur in diesem Browsertab. */
  const visited = ref<Hit[]>(readVisited())
  /** Seite und Nummer kommen vom Aufrufer: Bis zur Antwort kann längst eine andere Akte offen sein. */
  function visit(opened: PageKey, number: number, label: string, note: string) {
    const entry = String(number)
    visited.value = [{ page: opened, entry, label, note }, ...visited.value.filter((v) => v.page !== opened || v.entry !== entry)].slice(0, MAX_VISITED)
    try {
      sessionStorage.setItem(VISITED, JSON.stringify(visited.value))
    } catch {
      // Ohne Speicher gelten sie bis zum Neuladen.
    }
  }
  const mayLeave = () => !unsaved.value || window.confirm('Ungespeicherte Änderungen verwerfen?')
  const pages = computed(() => PAGES.filter((p) => (p.permission ? can(p.permission) : isOwner.value)))

  async function load() {
    try {
      await enter(await adminApi.session())
    } catch (e) {
      if (!handle(e)) phase.value = 'offline'
    }
  }

  async function enter(value: AdminSession) {
    session.value = value
    if (!value.verified) {
      phase.value = 'factor'
      return
    }
    if (['LIVE_VIEW', 'PLAYERS_VIEW', 'ALLIANCES', 'CONTENT', 'BULK'].some((p) => can(p as Permission))) {
      await loadChoices()
    }
    readPath()
    phase.value = 'ready'
  }

  async function loadChoices() {
    choices.value = await adminApi.choices()
  }

  function readPath() {
    const target = parsePath(location.pathname)
    const allowed = pages.value.some((p) => p.key === target.page)
    page.value = allowed ? target.page : pages.value[0]?.key
    id.value = allowed ? target.id : undefined
  }
  window.addEventListener('popstate', () => {
    if (phase.value !== 'ready') return
    const target = parsePath(location.pathname)
    if (stays(target.page, target.id) || mayLeave()) readPath()
    // Die Adresse ist schon gewechselt, also wieder auf die offene Seite stellen.
    else history.pushState(null, '', pathOf(page.value, id.value))
  })

  /** Das offene Formular bleibt dabei stehen, seine Änderungen gehen nicht verloren. */
  function stays(next?: PageKey, entry?: string | number) {
    const inside = typeof unsaved.value === 'object' ? unsaved.value.inside : undefined
    const wanted = String(entry ?? '')
    return inside !== undefined && next === page.value && (!inside || wanted === inside || wanted.startsWith(inside.endsWith('/') ? inside : `${inside}/`))
  }

  function go(next: PageKey, entry?: string | number) {
    if (!pages.value.some((p) => p.key === next)) return
    if (!stays(next, entry) && !mayLeave()) return
    history.pushState(null, '', pathOf(next, entry))
    page.value = next
    id.value = entry === undefined ? undefined : String(entry)
  }

  /** Abgelaufene Anmeldung oder abgelaufener zweiter Faktor führen zur passenden Ansicht. */
  function handle(e: unknown): boolean {
    if (!(e instanceof ApiError)) return false
    if (e.status === 401) phase.value = 'login'
    else if (e.status === 428) phase.value = 'factor'
    // Wer keine Teamrolle hat, bekommt für alle Adressen dieses Bereichs „nicht gefunden“.
    else if (e.status === 404 && phase.value === 'loading') phase.value = 'denied'
    else return false
    return true
  }

  /** Wie `game.attempt`, kennt zusätzlich den zweiten Faktor. */
  async function attempt<T>(action: () => Promise<T>): Promise<T | undefined> {
    try {
      return await action()
    } catch (e) {
      if (!handle(e)) game.toast(e instanceof Error ? e.message : 'Unbekannter Fehler', 'error')
      return undefined
    }
  }

  /** Führt eine Änderung aus und meldet den Erfolg. Ergebnis: ob sie geklappt hat. */
  async function run(success: string, action: () => Promise<unknown>): Promise<boolean> {
    const done = await attempt(async () => {
      await action()
      return true
    })
    if (done) game.toast(success, 'success')
    return done ?? false
  }

  const notify = (text: string, kind: 'success' | 'error' = 'success') => game.toast(text, kind)

  async function leave() {
    await attempt(adminApi.leave)
    sessionStorage.removeItem(VISITED)
    location.href = '/'
  }

  const buildingType = computed(() => new Map(choices.value?.buildingTypes.map((t) => [t.id, t])))
  const vehicleType = computed(() => new Map(choices.value?.vehicleTypes.map((t) => [t.id, t])))
  const equipmentType = computed(() => new Map(choices.value?.equipmentTypes.map((t) => [t.id, t])))
  /** Fahrzeuge und Ausrüstung zur Auswahl über ihren Schlüssel, `kind` nur bei Ausrüstung. */
  const offers = computed<{ value: string; label: string; kind?: EquipmentType['kind'] }[]>(() => [
    ...(choices.value?.vehicleTypes ?? []).map((t) => ({ value: t.key, label: t.shortName })),
    ...(choices.value?.equipmentTypes ?? []).map((t) => ({ value: t.key, label: t.shortName, kind: t.kind })),
  ])
  const departments = computed(() => [...new Set(choices.value?.buildingTypes.flatMap((t) =>
    [...t.capacity.departments, ...t.extensions.flatMap((e) => e.departments)]))].sort())
  /** Auswahl für die Formulare der Einsätze. Als Ausstattung zählt jeder Zahlenwert, den ein Fahrzeug mitbringen kann. */
  const missionChoices = computed<MissionChoices>(() => ({
    templates: choices.value?.templates ?? [],
    roles: choices.value?.roles ?? [],
    trainings: choices.value?.trainings ?? [],
    buildings: choices.value?.buildingTypes ?? [],
    departments: departments.value,
    capabilities: [...new Set((choices.value?.vehicleTypes ?? []).flatMap((t) =>
      Object.entries(t.capabilities).filter(([k, v]) => typeof v === 'number' && !/^refit|^topSpeed$/.test(k)).map(([k]) => k)))].sort().map((key) => ({ key })),
  }))

  return {
    phase, session, choices, page, id, unsaved, mayLeave, visited, visit, pages, isOwner, roles, roleName, ranks, rankName, rankSpan, patch, can, load, enter, loadChoices, go, attempt, run, notify, leave,
    buildingType, vehicleType, equipmentType, offers, departments, missionChoices,
  }
})
