import type { MissionOrg } from '@/lib/types'

/** Antworten des Servers, siehe Wiki.java und WikiReader.java. */
export type Unit = 'NUMBER' | 'CREDITS' | 'MINUTES' | 'SECONDS'
export interface Part { key: string; title: string; about: string; entries: number }
export interface Info { open: boolean; game: string | null; forum: string | null; sections: Part[] }
export interface Entry { path: string; title: string; name: string; org?: MissionOrg | null; group: string; values: number[] }
export interface Choice { key: string; label: string; kind?: string | null; entries: number }
export interface Listing {
  section: Part; columns: { label: string; unit: Unit }[]; orgs: Choice[]; groups: Choice[]; filter?: string | null; tags: Choice[]
  entries: Entry[]; total: number; page: number; pages: number
}
export interface Hits { section: string; title: string; total: number; entries: Entry[] }
export interface Item { text: string; path?: string | null; note?: string | null; links: { text: string; path: string }[] }
export interface Block { title: string; text?: string | null; items: Item[]; more?: { text: string; path: string } | null }
export interface Page {
  section: string; path: string; title: string; name: string; org?: MissionOrg | null; group: string; text: string
  facts: { label: string; value: string; path?: string | null }[]; blocks: Block[]; notes: { title: string; text: string }[]
  drawing?: { icon: string; org: MissionOrg; water: number; maxWater: number } | null
}
