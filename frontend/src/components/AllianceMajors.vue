<script setup lang="ts">
import { computed, ref } from 'vue'
import { useGame } from '@/game'
import { formatDuration, formatNumber } from '@/lib/format'
import { isMajor } from '@/lib/mission'
import { ORG_NAMES } from '@/lib/orgs'
import type { MajorTemplate, Org } from '@/lib/types'
import MajorDialog from './MajorDialog.vue'
import OrgIcon from './OrgIcon.vue'

const emit = defineEmits<{ close: [] }>()
const bound = ref<MajorTemplate>()
const game = useGame()
const running = computed(() => [...game.missions.values()].filter((m) => isMajor(m) && !m.global))
/** Sekunden bis zur nächsten erlaubten Großlage. */
const wait = computed(() => {
  const at = game.alliance?.majorAvailableAt
  return at ? Math.max(0, (new Date(at).getTime() - game.now) / 1000) : 0
})

/** Warum gerade keine Großlage beginnen kann. */
const blocked = computed(() => {
  const { majorMinMembers, maxMajors } = game.limits
  if (!game.has('majorMissions')) return 'Großlagen sind derzeit abgeschaltet.'
  if (!game.can('MAJOR')) return 'Dein Rang darf keine Großlagen starten.'
  if ((game.alliance?.members.length ?? 0) < majorMinMembers) return `Dafür braucht der Verbund mindestens ${majorMinMembers} Mitglieder.`
  if (running.value.length >= maxMajors) return 'Es läuft schon eine Großlage.'
  return wait.value > 0 ? `Nächste Großlage möglich in ${formatDuration(wait.value)}` : ''
})

const text = ref('')
const org = ref<Org | ''>('')
/** Alle Organisationen, die eine Lage braucht, nicht nur die federführende. */
const involved = (t: MajorTemplate) => [...new Set([t.org, ...t.requirements.filter((r) => r.type === 'personnel').map((r) => r.key as Org)])]
const orgs = computed(() => [...new Set(game.majorTemplates.flatMap(involved))].filter((o) => ORG_NAMES[o]))
/** Gesucht wird auch in den Anforderungen und beteiligten Organisationen, „THW“ findet so jede Lage, die das THW braucht. */
const words = (o: Org) => (o === 'thw' ? `${ORG_NAMES[o]} THW Technisches Hilfswerk` : ORG_NAMES[o] ?? '')
const found = computed(() => {
  const query = text.value.trim().toLowerCase()
  return game.majorTemplates
    .filter((t) => (!org.value || involved(t).includes(org.value))
      && [t.keyword, t.description, t.site?.name ?? '', ...t.requirements.map((r) => r.label), ...involved(t).map(words)].some((s) => s.toLowerCase().includes(query)))
    .sort((a, b) => a.credits - b.credits)
})

function start(template: MajorTemplate) {
  if (template.site) return void (bound.value = template)
  game.placing = { kind: 'major', name: template.keyword, template }
  emit('close')
}
</script>

<template>
  <div class="pane">
    <template v-if="running.length">
      <h3>Laufende Großlagen</h3>
      <button v-for="mission in running" :key="mission.id" class="card running" @click="game.dialog = { kind: 'mission', id: mission.id }">
        <strong>{{ mission.keyword }}</strong>
        <span class="muted">{{ mission.address }} · gestartet von {{ mission.ownerName }}</span>
      </button>
    </template>

    <h3>Großlagen starten</h3>
    <p v-if="blocked" class="wait">{{ blocked }}</p>
    <div v-if="game.majorTemplates.length" class="tools">
      <input v-model="text" class="input" type="search" placeholder="Lage, Fahrzeug oder THW" aria-label="Großlagen durchsuchen" />
      <select v-model="org" class="input" aria-label="Federführung">
        <option value="">Alle Organisationen</option>
        <option v-for="o in orgs" :key="o" :value="o">{{ ORG_NAMES[o] }}</option>
      </select>
      <span class="muted">{{ found.length }} von {{ game.majorTemplates.length }}, die kleinsten zuerst</span>
    </div>
    <div v-for="template in found" :key="template.key" class="card">
      <div class="row">
        <OrgIcon :org="template.org" :size="18" />
        <strong>{{ template.keyword }}</strong>
        <button
          v-if="game.can('MAJOR')" class="btn btn-small btn-primary push" :disabled="!!blocked"
          :aria-label="`${template.keyword} starten`" @click="start(template)"
        >
          Starten
        </button>
      </div>
      <p>{{ template.description }}</p>
      <p v-if="template.site"><strong>Ort: {{ template.site.name }}</strong></p>
      <p class="muted">Anforderungen: {{ template.requirements.map((r) => `${formatNumber(r.required)} ${r.label}`).join(', ') }}</p>
      <p class="muted">Reine Arbeitszeit {{ formatDuration(template.durationSeconds) }} · etwa {{ formatNumber(template.credits) }} Credits</p>
    </div>
    <p v-if="!game.majorTemplates.length" class="empty">Derzeit gibt es keine Großlagen.</p>
    <p v-else-if="!found.length" class="empty">Keine Großlage passt zu deiner Suche.</p>
    <MajorDialog v-if="bound?.site" :template="bound" :position="bound.site" @close="bound = undefined" @started="emit('close')" />
  </div>
</template>

<style scoped>
.tools { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }
.tools input { flex: 1 1 200px; min-width: 0; }
.tools select { width: auto; }
.push { margin-left: auto; }
.running { width: 100%; text-align: left; border-color: var(--brand-red); }
.wait { color: var(--fms-3); font-variant-numeric: tabular-nums; }
</style>
