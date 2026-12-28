export type Kind = 'UPDATE' | 'EVENT' | 'NEWS'
export interface Entry {
  kind: Kind
  path: string
  title: string
  teaser: string
  /** Fehlt bei sehr alten Versionen. */
  at?: string
  until?: string
  /** Nur der Tag ist bekannt. */
  day: boolean
  phase?: 'SOON' | 'RUNNING' | 'OVER'
  pinned: boolean
  image?: string
}
export interface Part { key: string; title: string; one: string; about: string; entries: number }
export interface Info { open: boolean; game?: string; forum?: string; wiki?: string; kinds: Part[]; now: Entry[] }
export interface Listing { entries: Entry[]; total: number; page: number; pages: number }
export interface Neighbor { path: string; title: string }
export interface Page { entry: Entry; text: string; facts: string[]; author?: string; changedAt?: string; newer?: Neighbor; older?: Neighbor }
