<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import QuickTimes from '../../components/QuickTimes.vue'
import { formatUntil, fromLocalInput, isActive, toLocalInput } from '../../dates'
import type { Account } from '../../types'
import { useRestrictions } from './restrictions'

const props = defineProps<{ account: Account }>()
const emit = defineEmits<{ changed: [] }>()
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
const until = ref('')
const muted = computed(() => isActive(props.account.mutedUntil))
watch(() => props.account.mutedUntil, (value) => (until.value = isActive(value) ? toLocalInput(value) : ''), { immediate: true })
</script>

<template>
  <form class="box" @submit.prevent="save('Spieler stummgeschaltet', { mutedUntil: fromLocalInput(until, account.mutedUntil) })">
    <h2>Stummschaltung</h2>
    <p v-if="muted"><span class="tag tag-bad">stumm</span> bis {{ formatUntil(account.mutedUntil!) }}</p>
    <p v-else class="muted">Darf schreiben. Stumm heißt: kein Chat, spielen geht weiter.</p>
    <QuickTimes v-model="until" />
    <label class="field">Stumm bis <input v-model="until" class="input" type="datetime-local" required /></label>
    <div class="actions">
      <button class="btn btn-primary" :disabled="busy || !until">{{ muted ? 'Ändern' : 'Stummschalten' }}</button>
      <button v-if="muted" type="button" class="btn" :disabled="busy" @click="save('Stummschaltung aufgehoben', { mutedUntil: undefined })">Aufheben</button>
    </div>
  </form>
</template>
