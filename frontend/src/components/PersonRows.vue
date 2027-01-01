<script setup lang="ts">
import { computed } from 'vue'
import { useGame } from '@/game'
import { ageText, DOCTOR, isAtScene, mayMeetDoctor, openDecisions, personStatus, treatmentProgress } from '@/lib/persons'
import type { Mission, Person, Vehicle } from '@/lib/types'
import SeverityTag from './SeverityTag.vue'

/** Patienten und Gefangene eines Einsatzes. `all` zeigt auch bereits abtransportierte. */
const props = defineProps<{ mission: Mission; all?: boolean }>()
const game = useGame()

/** Der Spieler kann hier jetzt etwas entscheiden. */
const decide = (person: Person) => {
  const vehicle = person.vehicleId ? game.vehicles.get(person.vehicleId) : undefined
  return !!vehicle && game.isMine(vehicle) && openDecisions(person) > 0
}
const persons = computed(() => props.mission.persons.filter((p) => props.all || isAtScene(p)))
const hasRole = (vehicle: Vehicle, role: string) => game.typeOf(vehicle)?.capabilities.roles?.includes(role) ?? false
const onSite = computed(() => game.vehiclesAt(props.mission).filter((v) => v.status === 4))
const doctorOnSite = computed(() => onSite.value.some((v) => hasRole(v, DOCTOR)))

const doctorsComing = computed(() => game.vehiclesAt(props.mission).filter((v) => game.isMine(v) && hasRole(v, DOCTOR) && !game.typeOf(v)?.capabilities.air))
const meets = (person: Person) => onSite.value.some((v) => game.isMine(v) && hasRole(v, person.role) && !props.mission.persons.some((p) => p.vehicleId === v.id))
  && mayMeetDoctor(person, game.withoutForeignMeetings(props.mission.persons), doctorOnSite.value, doctorsComing.value, game.limits?.rendezvousSeconds ?? 0, game.now)

/** Wartende, für die schon ein freies Fahrzeug vor Ort steht. Ihnen fehlt höchstens der Notarzt. */
const served = computed(() => {
  // Großraumfahrzeuge haben mehrere Plätze und kommen entsprechend oft vor.
  const free = onSite.value.flatMap((v) => Array<Vehicle>(Math.max(0, (game.typeOf(v)?.capabilities.persons ?? 1)
    - props.mission.persons.filter((p) => p.vehicleId === v.id).length)).fill(v))
  const result = new Set<number>()
  for (const person of props.mission.persons) {
    const index = person.state === 'WAITING' ? free.findIndex((v) => hasRole(v, person.role)) : -1
    if (index >= 0) {
      free.splice(index, 1)
      result.add(person.id)
    }
  }
  return result
})
</script>

<template>
  <ul v-if="persons.length" class="persons">
    <li v-for="person in persons" :key="person.id" :class="{ gone: !isAtScene(person) }">
      <span class="name">
        <span class="kind" :class="person.kind === 'PATIENT' ? 'org-ems' : 'org-police'">{{ person.kind === 'PATIENT' ? 'Patient' : 'Gefangener' }}</span>
        <SeverityTag v-if="person.kind === 'PATIENT' && (person.condition || !person.assessed)" :person="person" />
        <button v-if="isAtScene(person)" class="link open" :title="`Akte von ${person.name} öffnen`" @click="game.openPatient(mission.id, person.id)">{{ person.name }}</button>
        <template v-else>{{ person.name }}</template>
        <small v-if="person.detained" class="muted">Festgenommen, eine Streife begleitet den Transport</small>
        <small v-if="person.age !== undefined || person.condition || (all && person.department)" class="muted">{{ [ageText(person.age), person.condition, all && person.department, all && person.needsDoctor && 'Notarzt'].filter(Boolean).join(' · ') }}</small>
      </span>
      <span v-if="isAtScene(person)" class="bar" role="progressbar" :aria-label="`Versorgung ${person.name}`" :aria-valuenow="Math.round(treatmentProgress(person, game.now) * 100)">
        <span :style="{ width: `${treatmentProgress(person, game.now) * 100}%` }" />
      </span>
      <button
        v-if="person.state === 'READY' && !person.targetId && person.vehicleId && game.vehicles.has(person.vehicleId)" class="btn btn-small btn-primary"
        @click="game.openTransport(person.vehicleId)"
      >
        Ziel wählen
      </button>
      <button v-else-if="meets(person)" class="btn btn-small btn-primary" title="Losfahren und den Notarzt unterwegs treffen" @click="game.openPatient(mission.id, person.id)">Rendezvous</button>
      <button v-else-if="decide(person)" class="btn btn-small btn-primary" @click="game.openPatient(mission.id, person.id)">{{ person.condition && (!person.measures || (person.needsTransport && !person.course)) ? 'Behandeln' : 'Ziel anmelden' }}</button>
      <span v-else class="state" :class="{ wanted: person.state === 'WAITING' }">{{ personStatus(person, doctorOnSite, served.has(person.id)) }}</span>
    </li>
  </ul>
</template>

<style scoped>
.persons { margin: 0; padding: 0; list-style: none; display: grid; gap: 4px; }
li { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 8px; padding: 4px 8px; background: var(--surface-3); border-radius: var(--radius); }
.name { flex: 1 1 150px; min-width: 0; overflow-wrap: anywhere; }
.name small { display: block; }
.kind, .name :deep(.tag) { margin-right: 5px; }
.kind { padding: 0 5px; border-radius: var(--radius); background: var(--org); color: #fff; font-size: 11px; }
.bar { flex: 0 1 90px; height: 8px; background: var(--track); border-radius: var(--radius); overflow: hidden; }
.bar span { display: block; height: 100%; background: var(--mission-working); transition: width 0.5s linear; }
.wanted { color: #ffb3b3; font-weight: 600; }
.gone { opacity: 0.7; }
.open { color: var(--text); text-decoration: underline; text-decoration-color: var(--border); text-underline-offset: 3px; }
</style>
