<script setup lang="ts">
import { computed, reactive } from 'vue'
import QuickTimes from '../../components/QuickTimes.vue'
import { formatUntil, fromLocalInput, isActive, soonest, toLocalInput } from '../../dates'
import type { Account } from '../../types'
import { followServer, useRestrictions } from './restrictions'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
const muted = computed(() => isActive(props.account.mutedUntil))
const stored = () => ({ until: muted.value ? toLocalInput(props.account.mutedUntil) : '' })
const form = reactive(stored())
followServer(form, stored)
</script>

<template>
  <form class="box" @submit.prevent="save('Spieler stummgeschaltet', { mutedUntil: fromLocalInput(form.until, account.mutedUntil) })">
    <h2>Stummschaltung</h2>
    <p v-if="muted"><span class="tag tag-bad">stumm</span> bis {{ formatUntil(account.mutedUntil!) }}</p>
    <p v-else class="muted">Darf schreiben. Stumm heißt: kein Chat, spielen geht weiter.</p>
    <QuickTimes v-model="form.until" />
    <label class="field">Stumm bis <input v-model="form.until" class="input" type="datetime-local" :min="soonest()" required /></label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !form.until">{{ muted ? 'Ändern' : 'Stummschalten' }}</button>
      <button v-if="muted" type="button" class="btn" :disabled="busy" @click="save('Stummschaltung aufgehoben', { mutedUntil: undefined })">Aufheben</button>
    </div>
  </form>
</template>
