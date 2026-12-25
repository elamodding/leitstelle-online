<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useGame, type AllianceTab } from '@/game'
import AllianceAds from './AllianceAds.vue'
import AllianceBuildings from './AllianceBuildings.vue'
import AllianceJoin from './AllianceJoin.vue'
import AllianceMajors from './AllianceMajors.vue'
import AllianceMembers from './AllianceMembers.vue'
import AllianceOverview from './AllianceOverview.vue'
import AllianceRequests from './AllianceRequests.vue'
import AllianceSearch from './AllianceSearch.vue'
import AllianceTreasury from './AllianceTreasury.vue'
import BaseDialog from './BaseDialog.vue'

const props = defineProps<{ initial?: AllianceTab; join?: number }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()

const TABS: { key: AllianceTab; label: string }[] = [
  { key: 'overview', label: 'Übersicht' },
  { key: 'members', label: 'Mitglieder und Ränge' },
  { key: 'requests', label: 'Bewerbungen' },
  { key: 'treasury', label: 'Kasse' },
  { key: 'buildings', label: 'Gebäude' },
  { key: 'majors', label: 'Großlagen' },
  { key: 'ads', label: 'Werbung' },
  { key: 'rules', label: 'Regeln' },
]
const tabs = computed(() => TABS.filter((t) => (t.key !== 'requests' || game.can('MEMBERS')) && (t.key !== 'ads' || game.has('allianceAds'))))
const chosen = ref<AllianceTab>(props.initial ?? 'overview')
/** Ohne das Recht zum gewählten Reiter bleibt die Übersicht. */
const current = computed(() => (tabs.value.some((t) => t.key === chosen.value) ? chosen.value : 'overview'))
watch(() => props.initial, (tab) => (chosen.value = tab ?? 'overview'))
// Nach Gründung, Beitritt oder Austritt beginnt das Fenster wieder vorn.
watch(() => game.alliance?.id, () => (chosen.value = 'overview'))
/** Auch ein verlorenes Recht setzt zurück, damit der Reiter nicht später von selbst zurückspringt. */
watch(current, (tab) => (chosen.value = tab))

/** Verbund aus einem Link, bis die Seite verlassen wird. Im eigenen gibt es nichts beizutreten. */
const joining = ref(props.join)
watch(() => game.alliance?.id, (id) => id && (joining.value = undefined))
const applications = computed(() => game.alliance?.requests.filter((r) => r.kind === 'APPLICATION').length ?? 0)
const title = computed(() => (joining.value && joining.value !== game.alliance?.id ? 'Verbund beitreten' : game.alliance ? `${game.alliance.name} [${game.alliance.tag}]` : 'Verbund'))
</script>

<template>
  <BaseDialog :title="title" @close="emit('close')">
    <AllianceJoin v-if="joining && joining !== game.alliance?.id" :id="joining" @leave="joining = undefined" />
    <AllianceSearch v-else-if="!game.alliance" />
    <!-- Der Schlüssel verwirft Eingaben, sobald es ein anderer Verbund ist. -->
    <div v-else :key="game.alliance.id">
      <nav class="tabs" aria-label="Verbundseiten">
        <button v-for="tab in tabs" :key="tab.key" :aria-current="current === tab.key" @click="chosen = tab.key">
          {{ tab.label }}<span v-if="tab.key === 'requests' && applications" class="count">{{ applications }}</span>
        </button>
      </nav>
      <AllianceOverview v-if="current === 'overview'" />
      <AllianceMembers v-else-if="current === 'members'" />
      <AllianceRequests v-else-if="current === 'requests'" />
      <AllianceTreasury v-else-if="current === 'treasury'" />
      <AllianceBuildings v-else-if="current === 'buildings'" @close="emit('close')" />
      <AllianceMajors v-else-if="current === 'majors'" @close="emit('close')" />
      <AllianceAds v-else-if="current === 'ads'" />
      <div v-else class="pane">
        <p v-if="game.alliance.rules" class="multiline">{{ game.alliance.rules }}</p>
        <p v-else class="empty">Dein Verbund hat noch keine Regeln hinterlegt.</p>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.tabs { position: sticky; top: 0; z-index: 2; display: flex; flex-wrap: wrap; background: var(--surface-2); border-bottom: 1px solid var(--line); }
.tabs button { padding: 8px 10px; background: none; border: 0; border-bottom: 3px solid transparent; }
.tabs button[aria-current='true'] { border-color: var(--accent); color: #fff; font-weight: 600; }
.count { display: inline-block; min-width: 18px; margin-left: 5px; padding: 0 5px; border-radius: var(--radius); background: var(--brand-red); color: #fff; font-size: 11px; font-weight: 600; }

/* Gemeinsame Bausteine der Verbundseiten. */
:deep(.pane) { display: grid; grid-template-columns: minmax(0, 1fr); gap: 14px; padding: 14px; }
:deep(.pane h3) { font-size: 15px; }
:deep(.row) { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
:deep(.field) { display: grid; gap: 4px; font-weight: 600; }
:deep(.field .input) { font-weight: 400; }
:deep(textarea.input) { font: inherit; color: inherit; resize: vertical; }
:deep(.multiline) { white-space: pre-wrap; overflow-wrap: anywhere; }
:deep(.scroll) { overflow-x: auto; }
:deep(.card) { display: grid; gap: 6px; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: var(--radius); overflow-wrap: anywhere; }
:deep(.card.row) { display: flex; }
</style>
