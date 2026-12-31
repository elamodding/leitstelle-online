<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { inviteLink, isEmpty } from '@/creator'
import { formatNumber } from '@/lib/format'
import type { CreatorPlan } from '@/lib/types'
import { adminApi } from '../../api'
import ConfirmButton from '../../components/ConfirmButton.vue'
import PageTitle from '../../components/PageTitle.vue'
import TargetSearch from '../../components/TargetSearch.vue'
import RightBox from '../../components/RightBox.vue'
import { formatStamp } from '../../dates'
import { useAdmin } from '../../store'
import type { CreatorAdminCode, CreatorPlayer, Named } from '../../types'
import { useUnsaved } from '../../unsaved'
import PlanFields from './PlanFields.vue'

const props = defineProps<{ code?: CreatorAdminCode; template: CreatorPlan; address: string }>()
const emit = defineEmits<{ saved: []; changed: [] }>()
const admin = useAdmin()
const copy = (plan: CreatorPlan): CreatorPlan => JSON.parse(JSON.stringify(plan))
const form = reactive({ code: props.code?.code ?? '', active: props.code?.active ?? true, note: props.code?.note ?? '' })
const owner = ref<Named | undefined>(props.code && { id: props.code.userId, name: props.code.owner })
const plan = ref(copy(props.code?.plan ?? props.template))
const now = () => JSON.stringify([form, owner.value?.id, plan.value])
const saved = now()
const done = ref(false)
useUnsaved(() => !done.value && now() !== saved)
const busy = ref(false)
const valid = computed(() => !!owner.value && !isEmpty(plan.value.welcome) && plan.value.stages.every((s) => !isEmpty(s.reward)))

const players = ref<CreatorPlayer[]>()
async function loadPlayers() {
  if (props.code) players.value = await admin.attempt(() => adminApi.creatorPlayers(props.code!.id)) ?? players.value
}
onMounted(loadPlayers)
async function discount(player: CreatorPlayer) {
  if (await admin.run('Registrierung zählt nicht mehr', () => adminApi.discountCreator(props.code!.id, player.id))) {
    emit('changed')
    await loadPlayers()
  }
}

async function save() {
  busy.value = true
  const ok = await admin.run('Creator-Code gespeichert', () => adminApi.saveCreator(props.code?.id ?? 0, { ...form, code: form.code.trim(), userId: owner.value!.id, plan: plan.value }))
  busy.value = false
  if (!ok) return
  done.value = true
  emit('saved')
}
</script>

<template>
  <form class="page" @submit.prevent="save">
    <div class="page-head">
      
      <PageTitle :title="code ? code.code : 'Neuer Creator-Code'" />
    </div>
    <RightBox right="CREATORS_EDIT">
    <section class="box">
      <div class="fields">
        <label class="field">Code <input v-model="form.code" class="input" minlength="3" maxlength="20" pattern="[A-Za-z0-9_\-]{3,20}" title="3 bis 20 Zeichen: Buchstaben ohne Umlaute, Ziffern, Binde- oder Unterstrich" required /></label>
        <TargetSearch v-model="owner" kind="players" label="Gehört dem Spieler" />
        <label class="field full">Bemerkung, sieht nur das Team <input v-model="form.note" class="input" maxlength="500" placeholder="z. B. Name des Kanals" /></label>
        <label class="full"><input v-model="form.active" type="checkbox" /> Code gilt. Ohne Haken kann ihn niemand mehr eingeben, der Creator behält seine Belohnungen.</label>
      </div>
      <p class="muted">Groß- und Kleinschreibung ist beim Eingeben egal. Link: {{ form.code.trim() ? inviteLink(form.code.trim(), address) : 'erscheint, sobald ein Code dasteht' }}</p>
      <p v-if="code" class="muted">Stufen, die der Creator schon erhalten hat, zahlt das Spiel nach einer Änderung nicht noch einmal aus. Neue Stufen, die schon erreicht sind, gibt es beim Speichern sofort. Sobald sich jemand mit dem Code registriert hat, bleibt er bei seinem Spieler.</p>
    </section>
    <PlanFields v-model="plan" />
    </RightBox>
    <div class="actions">
      <button v-if="admin.can('CREATORS_EDIT')" class="btn btn-primary" :disabled="busy || !valid">Code speichern</button>
      <button type="button" class="btn" @click="admin.go('creator')">{{ admin.can('CREATORS_EDIT') ? 'Abbrechen' : 'Zurück' }}</button>
      <span v-if="!owner" class="muted">Wähle noch den Spieler, dem der Code gehört.</span>
    </div>
    <section v-if="code" class="box">
      <h2>Registrierungen</h2>
      <p v-if="players" class="muted">{{ formatNumber(players.length) }} {{ players.length === 1000 ? 'neueste ' : '' }}Spieler. Zweitkonten kannst du herausnehmen, dann zählen sie nicht mehr mit. Schon Ausgezahltes bleibt. Der Hinweis auf das gleiche Netz kann auch Familie oder Mitbewohner treffen.</p>
      <div v-if="players?.length" class="scroll">
        <table class="table">
          <thead><tr><th>Spieler</th><th>Wann</th><th>Wie</th><th>Hinweis</th><th /></tr></thead>
          <tbody>
            <tr v-for="p in players" :key="p.id">
              <td><a :href="`/admin/spieler/${p.id}`" @click.exact.prevent="admin.go('spieler', p.id)">{{ p.name }}</a></td><td>{{ formatStamp(p.createdAt) }}</td><td>{{ p.late ? 'nachgetragen' : 'bei der Registrierung' }}</td><td>{{ p.shared ? 'gleiches Netz wie der Creator oder ein anderer hier' : '' }}</td>
              <td><ConfirmButton v-if="admin.can('CREATORS_EDIT')" small title="Nicht mehr zählen" :text="`Die Registrierung von ${p.name} nicht mehr mitzählen?`" @confirm="discount(p)">Nicht zählen</ConfirmButton></td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>
  </form>
</template>
