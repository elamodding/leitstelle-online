<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import UiIcon from '@/components/UiIcon.vue'
import { GROUPS } from '../pages'
import { readStored, store } from '../remember'
import { useAdmin } from '../store'
import type { AdminTask } from '../types'

/** Navigation in Gruppen, die sich einklappen lassen. Wartet irgendwo etwas, steht die Zahl daneben, auch an der eingeklappten Gruppe. */
const props = defineProps<{ tasks: AdminTask[] }>()
const emit = defineEmits<{ opened: [] }>()
const admin = useAdmin()
const closed = ref(new Set(readStored('admin.closed', '').split(',').filter(Boolean)))

const groups = computed(() => GROUPS
  .map((g) => ({ ...g, pages: g.pages.filter((p) => admin.pages.includes(p)) }))
  .filter((g) => g.pages.length))
const waiting = (page: string) => props.tasks.filter((t) => t.badge && t.page === page).reduce((sum, t) => sum + t.count, 0)
const waitingIn = (pages: { key: string }[]) => pages.reduce((sum, p) => sum + waiting(p.key), 0)
const isOpen = (key: string) => !closed.value.has(key)

function toggle(key: string) {
  if (!closed.value.delete(key)) closed.value.add(key)
  store('admin.closed', [...closed.value].join(','))
}
// Die Gruppe der offenen Seite ist immer zu sehen, auch nach einem Sprung über die Suche.
watch(() => admin.page, (page) => {
  const group = GROUPS.find((g) => g.pages.some((p) => p.key === page))
  if (group) closed.value.delete(group.key)
}, { immediate: true })
function go(key: typeof GROUPS[number]['pages'][number]['key']) {
  admin.go(key)
  emit('opened')
}
</script>

<template>
  <nav aria-label="Verwaltung">
    <section v-for="group in groups" :key="group.key">
      <button type="button" class="group" :aria-expanded="isOpen(group.key)" @click="toggle(group.key)">
        {{ group.label }}
        <b v-if="!isOpen(group.key) && waitingIn(group.pages)" class="count">{{ waitingIn(group.pages) }}</b>
        <UiIcon :name="isOpen(group.key) ? 'up' : 'down'" :size="13" />
      </button>
      <template v-if="isOpen(group.key)">
        <a
          v-for="item in group.pages" :key="item.key" :href="`/admin/${item.key}`" :aria-current="admin.page === item.key ? 'page' : undefined"
          @click.exact.prevent="go(item.key)"
        ><UiIcon :name="item.icon" :size="16" /> <span>{{ item.label }}</span> <b v-if="waiting(item.key)" class="count" :aria-label="`${waiting(item.key)} offen`">{{ waiting(item.key) }}</b></a>
      </template>
    </section>
  </nav>
</template>

<style scoped>
nav { flex: 1; min-height: 0; overflow: auto; padding-bottom: 8px; }
.group { display: flex; align-items: center; gap: 6px; width: 100%; padding: 12px 12px 4px; background: none; border: 0; color: var(--text-muted); font: 600 12px var(--font-body); text-align: left; cursor: pointer; }
.group:hover { color: #fff; }
.group .ui-icon { margin-left: auto; }
.group .count + .ui-icon { margin-left: 0; }
.group .count { margin-left: auto; }
a { display: flex; align-items: center; gap: 9px; padding: 7px 12px; border-left: 3px solid transparent; color: var(--text); text-decoration: none; }
a span { min-width: 0; margin-right: auto; }
a .ui-icon { flex: none; color: var(--text-muted); }
a:hover { background: var(--surface-2); }
a[aria-current] { border-color: var(--accent); background: var(--surface-3); color: #fff; font-weight: 600; }
a[aria-current] .ui-icon { color: #fff; }
@media (pointer: coarse) { a { padding-block: 10px; } }
</style>
