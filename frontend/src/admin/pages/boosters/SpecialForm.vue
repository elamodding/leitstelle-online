<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue'
import type { Gift, SpecialReward } from '@/lib/types'
import { adminApi } from '../../api'
import { fromLocalInput, toLocalInput } from '../../dates'
import { useAdmin } from '../../store'
import GiftFields from './GiftFields.vue'
import PageTitle from '../../components/PageTitle.vue'
import RightBox from '../../components/RightBox.vue'

const props = defineProps<{ reward?: SpecialReward }>()
const emit = defineEmits<{ saved: [] }>()
const admin = useAdmin()
const MAX_BOOSTERS = 10
const r = props.reward
const form = reactive({
  title: r?.title ?? '', text: r?.text ?? '', credits: r?.credits ?? 10_000,
  start: toLocalInput(r?.startAt ?? new Date().toISOString()),
  end: toLocalInput(r?.endAt ?? new Date(Date.now() + 86_400_000).toISOString()),
  boosters: (r?.boosters ?? []).map((g) => ({ ...g })) as Gift[],
})
const busy = ref(false)
watch(form, () => (admin.unsaved = true), { deep: true })
onBeforeUnmount(() => (admin.unsaved = false))

async function save() {
  busy.value = true
  const { start, end, ...rest } = form
  const done = await admin.run('Belohnung gespeichert', () => adminApi.saveSpecial(r?.id ?? 0, {
    ...rest, startAt: fromLocalInput(start, r?.startAt) ?? '', endAt: fromLocalInput(end, r?.endAt) ?? '',
  }))
  busy.value = false
  if (!done) return
  admin.unsaved = false
  emit('saved')
}
</script>

<template>
  <form class="page" @submit.prevent="save">
    <div class="page-head">
      
      <PageTitle back="besondere" :title="reward ? reward.title : 'Neue besondere Belohnung'" />
    </div>
    <RightBox right="BOOSTERS_EDIT">
    <div class="box">
      <div class="fields">
        <label class="field">Name <input v-model="form.title" class="input" maxlength="60" required /></label>
        <label class="field">Abholbar ab <input v-model="form.start" class="input" type="datetime-local" required /></label>
        <label class="field">Abholbar bis <input v-model="form.end" class="input" type="datetime-local" required /></label>
        <label class="field">Credits <input v-model.number="form.credits" class="input" type="number" min="0" max="100000000" required /></label>
        <label class="field full">Text für die Spieler <textarea v-model="form.text" class="input" rows="3" maxlength="500" /></label>
      </div>
      <p class="muted">Die Zeiten gelten in der Zeitzone deines Browsers. Spieler sehen die Belohnung schon 14 Tage vorher angekündigt.</p>
    </div>
    <section v-for="(_, i) in form.boosters" :key="i" class="box">
      <div class="page-head">
        <h2>Booster {{ i + 1 }}</h2>
        <button type="button" class="btn btn-small" @click="form.boosters.splice(i, 1)">Entfernen</button>
      </div>
      <GiftFields v-model="form.boosters[i]!" />
    </section>
    <div class="actions">
      <button type="button" class="btn" :disabled="form.boosters.length >= MAX_BOOSTERS" @click="form.boosters.push({ kind: 'CREDITS', scope: 'PLAYER', factor: 2, minutes: 60 })">Booster hinzufügen</button>
    </div>
    </RightBox>
    <div class="actions">
      <button v-if="admin.can('BOOSTERS_EDIT')" class="btn btn-primary" :disabled="busy || (!form.credits && !form.boosters.length)">Belohnung speichern</button>
      <button type="button" class="btn" @click="admin.go('booster', 'besondere')">{{ admin.can('BOOSTERS_EDIT') ? 'Abbrechen' : 'Zurück' }}</button>
    </div>
  </form>
</template>

<style scoped>
.page-head h2 { margin-right: auto; }
</style>
