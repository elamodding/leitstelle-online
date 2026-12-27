<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import QuickTimes from '../../components/QuickTimes.vue'
import { FOREVER, formatUntil, fromLocalInput, isActive, isForever, toLocalInput } from '../../dates'
import type { Account } from '../../types'
import { useRestrictions } from './restrictions'

const props = defineProps<{ account: Account; self: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
const forever = ref(false)
const until = ref('')
const reason = ref('')
const banned = computed(() => isActive(props.account.bannedUntil))
watch(() => `${props.account.bannedUntil} ${props.account.banReason}`, () => {
  const end = banned.value ? props.account.bannedUntil! : undefined
  forever.value = !!end && isForever(end)
  until.value = forever.value ? '' : toLocalInput(end)
  reason.value = banned.value ? props.account.banReason ?? '' : ''
}, { immediate: true })

const ban = () => save('Konto gesperrt', { bannedUntil: forever.value ? FOREVER : fromLocalInput(until.value, props.account.bannedUntil), banReason: reason.value.trim() || undefined })
</script>

<template>
  <form class="box" @submit.prevent="ban">
    <h2>Sperre</h2>
    <p v-if="self" class="muted">Dich selbst kannst du nicht sperren.</p>
    <template v-else>
      <p v-if="banned"><span class="tag tag-bad">gesperrt</span> {{ isForever(account.bannedUntil!) ? 'dauerhaft' : `bis ${formatUntil(account.bannedUntil!)}` }}<template v-if="account.banReason">, „{{ account.banReason }}“</template></p>
      <p v-else class="muted">Nicht gesperrt. Eine Sperre beendet auch laufende Sitzungen.</p>
      <div class="actions">
        <QuickTimes v-if="!forever" v-model="until" :hours="[24, 72, 168, 720]" />
        <label class="check"><input v-model="forever" type="checkbox" /> Dauerhaft</label>
      </div>
      <div class="fields">
        <label v-if="!forever" class="field">Gesperrt bis <input v-model="until" class="input" type="datetime-local" required /></label>
        <label class="field">Grund <input v-model="reason" class="input" maxlength="300" /></label>
      </div>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || (!forever && !until)">{{ banned ? 'Sperre ändern' : 'Sperren' }}</button>
        <ConfirmButton v-if="banned" title="Sperre aufheben" :text="`${account.name} kann sich danach sofort wieder anmelden.`" :disabled="busy" @confirm="save('Sperre aufgehoben', { bannedUntil: undefined, banReason: undefined })">Sperre aufheben</ConfirmButton>
      </div>
    </template>
  </form>
</template>
