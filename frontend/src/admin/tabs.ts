import { computed } from 'vue'
import { TABS, type PageKey, type TabbedPage } from './pages'
import { useAdmin } from './store'

/** Der offene Reiter einer Seite, wie er in der Adresse steht. Was hinter dem Reiter folgt, ist `rest`. */
export function useTab<P extends TabbedPage>(page: P) {
  type Key = (typeof TABS)[P][number]['key']
  const admin = useAdmin()
  const tabs = TABS[page] as { key: Key; label: string; owner?: boolean }[]
  const tab = computed<Key>(() => tabs.find((t) => t.key === admin.id?.split('/')[0])?.key ?? tabs[0]!.key)
  const rest = computed(() => admin.id?.split('/').slice(1).join('/') || undefined)
  return { tabs, tab, rest, open: (key: Key) => key === tab.value && !rest.value || admin.go(page, key) }
}

/** Der offene Reiter in der Akte eines Eintrags, in der Adresse hinter dessen Nummer: `/admin/spieler/13/konto`. */
export function useEntryTab<K extends string>(page: PageKey, id: number, tabs: () => { key: K; label: string }[]) {
  const admin = useAdmin()
  const tab = computed<K>(() => tabs().find((t) => t.key === admin.id?.split('/')[1])?.key ?? tabs()[0]!.key)
  const open = (key: string) => key === tab.value || admin.go(page, key === tabs()[0]!.key ? id : `${id}/${key}`)
  return { tab, open }
}
