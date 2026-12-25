<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useGame, type AllianceTab } from '@/game'
import UiIcon from './UiIcon.vue'

const game = useGame()
const open = ref(false)
const root = useTemplateRef<HTMLDivElement>('root')

const PAGES: { tab: AllianceTab; label: string }[] = [
  { tab: 'overview', label: 'Übersicht' },
  { tab: 'members', label: 'Mitglieder und Ränge' },
  { tab: 'requests', label: 'Bewerbungen' },
  { tab: 'treasury', label: 'Kasse' },
  { tab: 'buildings', label: 'Gebäude' },
  { tab: 'majors', label: 'Großlagen' },
  { tab: 'ads', label: 'Werbung' },
  { tab: 'rules', label: 'Regeln' },
]
const pages = computed(() => PAGES.filter((p) => (p.tab !== 'requests' || game.can('MEMBERS')) && (p.tab !== 'ads' || game.has('allianceAds'))))
const applications = computed(() =>
  game.can('MEMBERS') ? (game.alliance?.requests.filter((r) => r.kind === 'APPLICATION').length ?? 0) : 0)
/** Ohne Verbund zählen die Einladungen. */
const count = computed(() =>
  game.alliance ? applications.value : game.allianceRequests.filter((r) => r.kind === 'INVITATION').length)

watch(() => game.alliance?.id, () => (open.value = false))

function toggle() {
  if (game.alliance) open.value = !open.value
  else game.dialog = { kind: 'alliance' }
}
function choose(tab: AllianceTab) {
  open.value = false
  game.dialog = { kind: 'alliance', tab }
}
function onOutside(event: MouseEvent) {
  if (!root.value?.contains(event.target as Node)) open.value = false
}
onMounted(() => document.addEventListener('click', onOutside))
onBeforeUnmount(() => document.removeEventListener('click', onOutside))
</script>

<template>
  <div ref="root" class="alliance" @keydown.esc="open = false">
    <button class="item" data-guide="alliance-open" :aria-expanded="game.alliance ? open : undefined" @click="toggle">
      <UiIcon name="people" :size="20" /><span>Verbund</span><b v-if="count" :aria-label="game.alliance ? `${count} offene Bewerbungen` : `${count} Einladungen`">{{ count }}</b>
    </button>
    <ul v-if="open && game.alliance">
      <li v-for="page in pages" :key="page.tab">
        <button @click="choose(page.tab)">
          <span>{{ page.label }}</span>
          <span v-if="page.tab === 'requests' && applications" class="count">{{ applications }}</span>
        </button>
      </li>
    </ul>
  </div>
</template>

<style scoped>
.alliance { position: relative; }
ul { position: absolute; z-index: 1300; top: 0; left: calc(100% + 6px); width: 230px; margin: 0; padding: 6px; list-style: none; background: var(--surface-3); border: 1px solid var(--border); border-radius: var(--radius); box-shadow: var(--shadow); }
li button { display: flex; align-items: center; justify-content: space-between; width: 100%; padding: 8px; background: none; border: 0; border-radius: var(--radius); text-align: left; }
li button:hover { background: var(--surface-1); }
.count { display: inline-block; min-width: 18px; margin-left: 5px; padding: 0 5px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; font-weight: 600; text-align: center; }
/* Die Leiste scrollt dann und würde die Liste abschneiden. */
@media (min-width: 1200px) and (max-height: 620px) { ul { position: fixed; top: 60px; left: 98px; right: auto; max-height: calc(100vh - 70px); overflow: auto; } }
/* Auf schmalen Bildschirmen klappt die Liste im Hauptmenü auf. */
@media (max-width: 1199px) {
  .alliance { flex: none; }
  ul { position: static; width: auto; border: 0; box-shadow: none; }
  li button { min-height: 40px; }
}
</style>
