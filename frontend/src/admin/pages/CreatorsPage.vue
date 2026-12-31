<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { inviteLink, isEmpty, rewardText } from '@/creator'
import { formatNumber } from '@/lib/format'
import type { CreatorPlan } from '@/lib/types'
import { adminApi } from '../api'
import EmptyNote from '../components/EmptyNote.vue'
import ConfirmButton from '../components/ConfirmButton.vue'
import HelpNote from '../components/HelpNote.vue'
import PageTitle from '../components/PageTitle.vue'
import RightBox from '../components/RightBox.vue'
import { useAdmin } from '../store'
import type { CreatorAdminCode, CreatorOverview } from '../types'
import { useUnsaved } from '../unsaved'
import CodeForm from './creators/CodeForm.vue'
import PlanFields from './creators/PlanFields.vue'

const admin = useAdmin()
const data = ref<CreatorOverview>()
/** Offene Vorlage, `undefined` solange sie zu ist. */
const template = ref<CreatorPlan>()
const busy = ref(false)
const copied = ref(0)
useUnsaved(() => !!template.value && JSON.stringify(template.value) !== JSON.stringify(data.value?.plan))

async function load() {
  data.value = await admin.attempt(adminApi.creators) ?? data.value
}
onMounted(load)
const address = computed(() => data.value?.address ?? location.origin)
/** `neu` öffnet ein leeres Formular, sonst die Nummer des Codes. */
const edited = computed(() => data.value?.codes.find((c) => String(c.id) === admin.id))
const nextOf = (code: CreatorAdminCode) => code.plan.stages.find((s) => s.count > code.registrations)?.count

async function saved() {
  await load()
  admin.go('creator')
}
async function toggle(c: CreatorAdminCode) {
  if (await admin.run(c.active ? 'Code abgeschaltet' : 'Code eingeschaltet', () => adminApi.activateCreator(c.id, !c.active))) await load()
}
async function remove(c: CreatorAdminCode) {
  if (await admin.run('Code gelöscht', () => adminApi.deleteCreator(c.id))) await load()
}
async function copy(c: CreatorAdminCode) {
  const done = await navigator.clipboard?.writeText(inviteLink(c.code, address.value)).then(() => true, () => false) ?? false
  if (done) copied.value = c.id
}
async function savePlan() {
  busy.value = true
  const ok = await admin.run('Vorlage gespeichert', () => adminApi.saveCreatorPlan(template.value!))
  busy.value = false
  if (!ok) return
  await load()
  template.value = undefined
}
</script>

<template>
  <CodeForm v-if="data && admin.id && (admin.id === 'neu' || edited)" :key="admin.id" :code="edited" :template="data.plan" :address="address" @saved="saved" @changed="load" />
  <section v-else class="page">
    <div class="page-head"><PageTitle /><button v-if="admin.can('CREATORS_EDIT')" class="btn btn-primary" @click="admin.go('creator', 'neu')">Neuer Code</button></div>
    <p v-if="data && !data.enabled" role="alert">Creator-Codes sind zurzeit abgeschaltet. Einschalten kannst du sie unter „System“ bei den Funktionen.</p>
    <HelpNote>Neue Spieler geben den Code bei der Registrierung ein oder öffnen den Link. Wer sich vor den Creator-Codes registriert hat, wird beim Öffnen der Seite gefragt, wie oft, steht unter „System“ bei „Start“.</HelpNote>
    <div v-if="data?.codes.length" class="scroll">
      <table class="table">
        <thead><tr><th>Code</th><th>Spieler</th><th class="num">Registrierungen</th><th class="num">Nächste Stufe</th><th>Neue Spieler bekommen</th><th>Stand</th><th /></tr></thead>
        <tbody>
          <tr v-for="c in data.codes" :key="c.id">
            <td><b>{{ c.code }}</b><br /><span class="muted">{{ c.note }}</span></td>
            <td><a :href="`/admin/spieler/${c.userId}`" @click.exact.prevent="admin.go('spieler', c.userId)">{{ c.owner }}</a></td>
            <td class="num">{{ formatNumber(c.registrations) }}</td>
            <td class="num">{{ nextOf(c) ? formatNumber(nextOf(c)!) : 'alle erreicht' }}</td>
            <td>{{ rewardText(c.plan.welcome) }}</td>
            <td><span class="tag" :class="{ 'tag-good': c.active }">{{ c.active ? 'gilt' : 'abgeschaltet' }}</span></td>
            <td><div class="tools">
              <button class="btn btn-small" :aria-label="`${c.code} ${admin.can('CREATORS_EDIT') ? 'bearbeiten' : 'ansehen'}`" @click="admin.go('creator', c.id)">{{ admin.can('CREATORS_EDIT') ? 'Bearbeiten' : 'Ansehen' }}</button>
              <button class="btn btn-small" @click="copy(c)">{{ copied === c.id ? 'Kopiert' : 'Link kopieren' }}</button>
              <button v-if="admin.can('CREATORS_EDIT')" class="btn btn-small" @click="toggle(c)">{{ c.active ? 'Abschalten' : 'Einschalten' }}</button>
              <ConfirmButton v-if="admin.can('CREATORS_EDIT')" small title="Löschen" :text="`„${c.code}“ löschen? Die Zählung geht verloren. Schon Ausgezahltes bleibt. Zum Pausieren reicht Abschalten.`" @confirm="remove(c)">Löschen</ConfirmButton>
            </div></td>
          </tr>
        </tbody>
      </table>
    </div>
    <EmptyNote v-else-if="data" icon="share" title="Noch keine Codes">Mit „Neuer Code“ gibst du einem Creator seinen eigenen Code und Link.</EmptyNote>

    <section class="box">
      <div class="page-head">
        <h2>Vorlage für neue Codes</h2>
        <button v-if="!template" class="btn" :disabled="!data" @click="template = JSON.parse(JSON.stringify(data!.plan))">{{ admin.can('CREATORS_EDIT') ? 'Vorlage bearbeiten' : 'Vorlage ansehen' }}</button>
      </div>
      <p class="muted">Mit diesen Belohnungen beginnt jeder neue Code. Bei jedem Code lassen sie sich einzeln ändern, vorhandene Codes behalten ihre.</p>
    </section>
    <form v-if="template" @submit.prevent="savePlan">
      <RightBox right="CREATORS_EDIT"><PlanFields v-model="template" /></RightBox>
      <div class="actions">
        <button v-if="admin.can('CREATORS_EDIT')" class="btn btn-primary" :disabled="busy || isEmpty(template.welcome) || template.stages.some((s) => isEmpty(s.reward))">Vorlage speichern</button>
        <button type="button" class="btn" @click="template = undefined">{{ admin.can('CREATORS_EDIT') ? 'Abbrechen' : 'Schließen' }}</button>
      </div>
    </form>
  </section>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
.tools { display: flex; gap: 4px; justify-content: flex-end; }
form { display: grid; gap: 14px; }
</style>
