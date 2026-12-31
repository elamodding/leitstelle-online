<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { APPLICATION_STATE, undecided } from '@/lib/application'
import { formatDate } from '@/lib/format'
import { rankAt } from '@/lib/ranks'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import RankOptions from '../../components/RankOptions.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { Role, TeamApplication } from '../../types'
import { useUnsaved } from '../../unsaved'

const props = defineProps<{ application: TeamApplication }>()
const emit = defineEmits<{ changed: [] }>()
const admin = useAdmin()
const note = ref(props.application.note)
const reply = ref('')
const rank = ref<Role | ''>('')
const busy = ref(false)
/** Jemand anderes hat die Notiz geändert, während hier auch jemand schrieb. */
const other = ref<string>()
watch(() => props.application.note, (now, before) => {
  if (note.value === before) note.value = now
  else if (note.value !== now) other.value = now
})
const open = computed(() => undecided(props.application.state))
useUnsaved(() => note.value !== props.application.note || (open.value && !!reply.value.trim()))

async function work<T>(done: string, call: () => Promise<T>) {
  busy.value = true
  const ok = await admin.run(done, call)
  busy.value = false
  // Auch nach einem Fehler: Vielleicht hat inzwischen jemand anderes entschieden.
  emit('changed')
  return ok
}
const mark = (review: boolean) => work('Gespeichert', () => adminApi.editApplication(props.application.id, { review }))
async function writeNote() {
  await adminApi.editApplication(props.application.id, { note: note.value, noteSeen: props.application.note })
  other.value = undefined
}
const saveNote = () => work('Notiz gespeichert', writeNote)
async function decide(accept: boolean) {
  // Eine angefangene Notiz soll beim Entscheiden nicht verloren gehen.
  if (await work(accept ? 'Bewerbung angenommen' : 'Bewerbung abgelehnt', async () => {
    if (note.value !== props.application.note) await writeNote()
    await adminApi.decideApplication(props.application.id, accept, reply.value)
  })) reply.value = ''
}
async function remove() {
  if (await admin.run('Bewerbung gelöscht', () => adminApi.deleteApplication(props.application.id))) {
    note.value = props.application.note
    reply.value = ''
    admin.go('bewerbungen')
  }
}
const promote = () => rank.value && work('Teamrang vergeben', () => adminApi.setRole(props.application.userId, rank.value as Role))
</script>

<template>
  <div class="actions"><button class="btn btn-small" @click="admin.go('bewerbungen')">Zurück zu allen</button></div>
  <div class="boxes">
    <section class="box">
      <div class="page-head">
        <h2>{{ application.name }} als {{ application.post }}</h2>
        <span class="tag" :class="{ 'tag-bad': application.state === 'NEW', 'tag-good': application.state === 'ACCEPTED' }">{{ application.state === 'NEW' ? 'Neu' : APPLICATION_STATE[application.state] }}</span>
      </div>
      <dl class="answers"><template v-for="(a, i) in application.answers" :key="i"><dt>{{ a.question }}</dt><dd>{{ a.answer }}</dd></template></dl>
    </section>
    <div class="side">
      <section class="box">
        <h2>Zum Konto</h2>
        <dl class="facts">
          <dt>Beworben</dt><dd>{{ formatStamp(application.createdAt) }}</dd>
          <dt>Spielt seit</dt><dd>{{ formatDate(application.registeredAt) }}</dd>
          <dt>Rang im Spiel</dt><dd>{{ rankAt(admin.ranks, application.rankPoints)?.name ?? '–' }}</dd>
          <template v-if="admin.can('PLAYERS_VIEW')">
            <dt>Zuletzt da</dt><dd>{{ application.lastSeen ? formatStamp(application.lastSeen) : '–' }}</dd>
            <dt>Verwarnungen</dt><dd>{{ application.warnings || 'keine' }}</dd>
            <dt>Discord</dt><dd>{{ application.discord ?? 'nicht verknüpft' }}</dd>
          </template>
          <template v-if="application.role !== 'PLAYER'"><dt>Teamrang</dt><dd>{{ admin.roleName(application.role) }}</dd></template>
        </dl>
        <div v-if="admin.can('PLAYERS_VIEW')" class="actions"><button class="btn btn-small" @click="admin.go('spieler', application.userId)">Konto öffnen</button></div>
      </section>
      <section class="box">
        <h2>Notiz fürs Team</h2>
        <RightBox right="APPLICATIONS_DECIDE">
        <label class="field">Sieht nur, wer Bewerbungen lesen darf <textarea v-model="note" class="input" rows="4" maxlength="4000" /></label>
        <p v-if="other !== undefined" class="alert" role="alert">{{ other ? `Inzwischen steht hier von jemand anderem: „${other}“.` : 'Jemand anderes hat die Notiz inzwischen geleert.' }} Speicherst du jetzt, ersetzt dein Text diese Notiz.</p>
        <div class="actions">
          <button class="btn" :disabled="busy || note === application.note" @click="saveNote">Notiz speichern</button>
          <button v-if="application.state === 'NEW'" class="btn" :disabled="busy" @click="mark(true)">Als „Wird geprüft“ markieren</button>
          <button v-else-if="application.state === 'REVIEW'" class="btn" :disabled="busy" @click="mark(false)">Wieder auf „Neu“ setzen</button>
        </div>
        </RightBox>
      </section>
      <section v-if="open && admin.can('APPLICATIONS_DECIDE')" class="box">
        <h2>Entscheiden</h2>
        <label class="field">Nachricht an {{ application.name }} (freiwillig) <textarea v-model="reply" class="input" rows="5" maxlength="2000" placeholder="Zum Beispiel, wie es weitergeht oder woran es lag" /></label>
        <p class="muted">Im Postfach steht zuerst, ob es geklappt hat, darunter deine Nachricht.</p>
        <div class="actions">
          <ConfirmButton title="Annehmen" :text="`Bewerbung von „${application.name}“ annehmen? Die Nachricht geht sofort ins Postfach. Einen Teamrang gibt es dadurch noch nicht.`" :disabled="busy" @confirm="decide(true)">Annehmen</ConfirmButton>
          <ConfirmButton title="Ablehnen" :text="`Bewerbung von „${application.name}“ ablehnen? Die Nachricht geht sofort ins Postfach.`" :disabled="busy" @confirm="decide(false)">Ablehnen</ConfirmButton>
        </div>
      </section>
      <section v-else-if="!open" class="box">
        <h2>{{ APPLICATION_STATE[application.state] }}</h2>
        <p>{{ application.decidedAt && formatStamp(application.decidedAt) }}<template v-if="application.decidedBy"> von {{ application.decidedBy }}</template></p>
        <p v-if="application.reply" class="reply">{{ application.reply }}</p>
        <form v-if="application.state === 'ACCEPTED' && application.role === 'PLAYER' && admin.isOwner" class="actions" @submit.prevent="promote">
          <label class="field">Teamrang geben <select v-model="rank" class="input" required><option value="" disabled>Bitte wählen</option><RankOptions /></select></label>
          <button class="btn btn-primary" :disabled="busy || !rank">Teamrang vergeben</button>
        </form>
        <p v-else-if="application.state === 'ACCEPTED' && application.role === 'PLAYER'" class="muted">Den Teamrang vergibt der Owner.</p>
      </section>
      <div v-if="admin.can('APPLICATIONS_DECIDE')" class="actions"><ConfirmButton small title="Löschen" :text="`Bewerbung von „${application.name}“ endgültig löschen? Der Spieler erfährt davon nichts und kann sich gleich wieder bewerben.`" @confirm="remove">Bewerbung löschen</ConfirmButton></div>
    </div>
  </div>
</template>

<style scoped>
.side { display: grid; gap: 14px; align-content: start; }
.answers { margin: 0; }
.answers dt { color: var(--text-muted); font-weight: 600; }
.answers dd { margin: 2px 0 16px; max-width: 80ch; white-space: pre-line; overflow-wrap: anywhere; }
.facts { display: grid; grid-template-columns: auto 1fr; gap: 4px 14px; margin: 0; }
.facts dt { color: var(--text-muted); }
.facts dd { margin: 0; overflow-wrap: anywhere; }
.reply { padding-left: 10px; border-left: 3px solid var(--border); white-space: pre-line; overflow-wrap: anywhere; }
textarea { font: inherit; resize: vertical; }
form.actions { align-items: end; }
</style>
