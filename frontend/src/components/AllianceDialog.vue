<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useGame, type AllianceTab } from '@/game'
import { useBoard } from '@/board'
import { useFunds, useMarket } from '@/lists'
import { PAGES } from '@/lib/alliance'
import AllianceAds from './AllianceAds.vue'
import AllianceBuildings from './AllianceBuildings.vue'
import AllianceCalendar from './AllianceCalendar.vue'
import AllianceForum from './AllianceForum.vue'
import AllianceFunds from './AllianceFunds.vue'
import AllianceGrants from './AllianceGrants.vue'
import AlliancePolls from './AlliancePolls.vue'
import AllianceCourses from './AllianceCourses.vue'
import AllianceEvents from './AllianceEvents.vue'
import AllianceJoin from './AllianceJoin.vue'
import AllianceMajors from './AllianceMajors.vue'
import AllianceMarket from './AllianceMarket.vue'
import AllianceMembers from './AllianceMembers.vue'
import AllianceOverview from './AllianceOverview.vue'
import AllianceProfileForm from './AllianceProfileForm.vue'
import AllianceRequests from './AllianceRequests.vue'
import AllianceSearch from './AllianceSearch.vue'
import FormattedText from './FormattedText.vue'
import AllianceTreasury from './AllianceTreasury.vue'
import BaseDialog from './BaseDialog.vue'
import UiIcon from './UiIcon.vue'

const props = defineProps<{ initial?: AllianceTab; join?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()

const BOARD: string[] = ['calendar', 'polls', 'forum']
const board = useBoard()
const market = useMarket()
const funds = useFunds()
const count = (key: AllianceTab) => (key === 'requests' ? applications.value : key === 'calendar' ? board.dates : key === 'polls' ? board.polls : key === 'forum' ? board.topics : key === 'market' ? market.incoming.length : key === 'grants' ? funds.waiting.length : 0)
const tabs = computed(() => PAGES.filter((p) => (p.key !== 'requests' || game.can('MEMBERS')) && (p.key !== 'market' || market.available) && (p.key !== 'funds' && p.key !== 'grants' || funds.available) && (p.key !== 'ads' || game.has('allianceAds'))
  && (!BOARD.includes(p.key) || game.has('allianceBoard'))
  && (p.key !== 'profile' || game.can('PROFILE'))))
const chosen = ref<AllianceTab>(props.initial ?? 'overview')
/** Ohne das Recht zum gewählten Reiter bleibt die Übersicht. */
const current = computed(() => (tabs.value.some((t) => t.key === chosen.value) ? chosen.value : 'overview'))
watch(() => props.initial, (tab) => (chosen.value = tab ?? 'overview'))
// Nach Gründung, Beitritt oder Austritt beginnt das Fenster wieder vorn.
watch(() => game.alliance?.id, () => (chosen.value = 'overview'))
/** Auch ein verlorenes Recht setzt zurück, damit der Reiter nicht später von selbst zurückspringt. */
watch(current, (tab) => (chosen.value = tab))

const page = useTemplateRef<HTMLElement>('page')
const menu = useTemplateRef<HTMLElement>('menu')
/** Am Handy liegt der gewählte Reiter sonst außerhalb des Bilds. */
const showTab = () => menu.value?.querySelector('[aria-current=true]')?.scrollIntoView({ block: 'nearest', inline: 'center' })
watch(current, () => {
  page.value?.scrollTo(0, 0)
  showTab()
}, { flush: 'post' })
onMounted(showTab)

/** Verbund aus einem Link, bis die Seite verlassen wird. Im eigenen gibt es nichts beizutreten. */
const joining = ref(props.join)
watch(() => game.alliance?.id, (id) => id && (joining.value = undefined))
const applications = computed(() => game.alliance?.requests.filter((r) => r.kind === 'APPLICATION').length ?? 0)
const title = computed(() => (joining.value && joining.value !== game.alliance?.id ? 'Verbund beitreten' : game.alliance ? `${game.alliance.name} [${game.alliance.tag}]` : 'Verbund'))
</script>

<template>
  <BaseDialog :title="title" :wide="!!game.alliance && !(joining && joining !== game.alliance.id)" @close="emit('close')">
    <AllianceJoin v-if="joining && joining !== game.alliance?.id" :id="joining" @leave="joining = undefined" />
    <AllianceSearch v-else-if="!game.alliance" />
    <!-- Der Schlüssel verwirft Eingaben, sobald es ein anderer Verbund ist. -->
    <div v-else :key="game.alliance.id" class="shell" :style="{ '--own': game.alliance.color }">
      <nav ref="menu" aria-label="Verbundseiten">
        <button v-for="tab in tabs" :key="tab.key" :aria-current="current === tab.key" @click="chosen = tab.key">
          <UiIcon :name="tab.icon" :size="18" /><span>{{ tab.label }}</span><b v-if="count(tab.key)">{{ count(tab.key) }}</b>
        </button>
      </nav>
      <main ref="page" tabindex="-1">
        <AllianceOverview v-if="current === 'overview'" @open="chosen = $event" />
        <AllianceCalendar v-else-if="current === 'calendar'" />
        <AlliancePolls v-else-if="current === 'polls'" />
        <AllianceForum v-else-if="current === 'forum'" />
        <AllianceMembers v-else-if="current === 'members'" />
        <AllianceRequests v-else-if="current === 'requests'" />
        <AllianceTreasury v-else-if="current === 'treasury'" />
        <AllianceBuildings v-else-if="current === 'buildings'" @close="emit('close')" />
        <AllianceCourses v-else-if="current === 'courses'" />
        <AllianceMajors v-else-if="current === 'majors'" @close="emit('close')" />
        <AllianceEvents v-else-if="current === 'events'" @close="emit('close')" />
        <AllianceMarket v-else-if="current === 'market'" />
        <AllianceFunds v-else-if="current === 'funds'" />
        <AllianceGrants v-else-if="current === 'grants'" />
        <AllianceAds v-else-if="current === 'ads'" />
        <AllianceProfileForm v-else-if="current === 'profile'" @saved="chosen = 'overview'" />
        <div v-else class="pane">
          <h3>Regeln</h3>
          <FormattedText v-if="game.alliance.rules" :text="game.alliance.rules" />
          <p v-else class="empty">Dein Verbund hat noch keine Regeln hinterlegt.</p>
        </div>
      </main>
    </div>
  </BaseDialog>
</template>

<style scoped>
.shell { display: grid; grid-template-columns: 224px minmax(0, 1fr); height: 100%; }
nav { display: flex; flex-direction: column; gap: 2px; padding: 10px 8px; background: var(--surface-2); border-right: 1px solid var(--line); overflow: auto; }
nav button { display: flex; flex: none; align-items: center; gap: 10px; min-height: 42px; padding: 8px 10px; background: none; border: 0; border-left: 3px solid transparent; border-radius: var(--radius); color: var(--text-muted); font-size: 15px; text-align: left; white-space: nowrap; }
nav button:hover { background: var(--surface-3); color: #fff; }
nav button[aria-current='true'] { border-color: var(--own); background: var(--surface-3); color: #fff; font-weight: 600; }
nav b { min-width: 18px; margin-left: auto; padding: 0 5px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; text-align: center; }
main { min-width: 0; overflow: auto; }
/* Am Handy liegen die Seiten in einer Reihe zum Wischen. */
@media (max-width: 900px) {
  .shell { grid-template-columns: minmax(0, 1fr); grid-template-rows: auto minmax(0, 1fr); }
  nav { flex-direction: row; padding: 0 6px; border-right: 0; border-bottom: 1px solid var(--line); }
  nav button { padding: 8px 10px; border-left: 0; border-bottom: 3px solid transparent; border-radius: 0; }
}

/* Gemeinsame Bausteine der Verbundseiten. */
:deep(.pane) { display: grid; grid-template-columns: minmax(0, 1fr); gap: 14px; max-width: 1500px; padding: 18px 18px 130px; }
:deep(.pane h3) { font-size: 17px; }
:deep(.row) { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
:deep(.field) { display: grid; gap: 4px; font-weight: 600; }
:deep(.field .input) { font-weight: 400; }
:deep(textarea.input) { font: inherit; color: inherit; resize: vertical; }
:deep(.multiline) { white-space: pre-wrap; overflow-wrap: anywhere; }
:deep(.scroll) { overflow-x: auto; }
:deep(.card) { display: grid; gap: 6px; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); overflow-wrap: anywhere; }
:deep(.card.row) { display: flex; }
</style>
