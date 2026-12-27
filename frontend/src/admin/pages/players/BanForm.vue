<script setup lang="ts">
import { computed, reactive } from 'vue'
import ConfirmButton from '../../components/ConfirmButton.vue'
import QuickTimes from '../../components/QuickTimes.vue'
import { FOREVER, formatUntil, fromLocalInput, isActive, isForever, soonest, toLocalInput } from '../../dates'
import type { Account } from '../../types'
import { followServer, useRestrictions } from './restrictions'

const props = defineProps<{ account: Account; self: boolean }>()
const emit = defineEmits<{ changed: [] }>()
const { busy, save } = useRestrictions(() => props.account, () => emit('changed'))
const banned = computed(() => isActive(props.account.bannedUntil))
function stored() {
  const end = banned.value ? props.account.bannedUntil! : undefined
  const forever = !!end && isForever(end)
  return { forever, until: forever ? '' : toLocalInput(end), reason: banned.value ? props.account.banReason ?? '' : '' }
}
const form = reactive(stored())
followServer(form, stored)

const ban = () => save('Konto gesperrt', { bannedUntil: form.forever ? FOREVER : fromLocalInput(form.until, props.account.bannedUntil), banReason: form.reason.trim() || undefined })
</script>

<template>
  <form class="box" @submit.prevent="ban">
    <h2>Sperre</h2>
    <p v-if="self" class="muted">Dich selbst kannst du nicht sperren.</p>
    <template v-else>
      <p v-if="banned"><span class="tag tag-bad">gesperrt</span> {{ isForever(account.bannedUntil!) ? 'dauerhaft' : `bis ${formatUntil(account.bannedUntil!)}` }}<template v-if="account.banReason">, „{{ account.banReason }}“</template></p>
      <p v-else class="muted">Nicht gesperrt. Eine Sperre beendet auch laufende Sitzungen.</p>
      <div class="actions">
        <QuickTimes v-if="!form.forever" v-model="form.until" :hours="[24, 72, 168, 720]" />
        <label class="check"><input v-model="form.forever" type="checkbox" /> Dauerhaft</label>
      </div>
      <div class="fields">
        <label v-if="!form.forever" class="field">Gesperrt bis <input v-model="form.until" class="input" type="datetime-local" :min="soonest()" required /></label>
        <label class="field">Grund <input v-model="form.reason" class="input" maxlength="300" /></label>
      </div>
      <div class="actions">
        <button class="btn btn-primary" :disabled="busy || (!form.forever && !form.until)">{{ banned ? 'Sperre ändern' : 'Sperren' }}</button>
        <ConfirmButton v-if="banned" title="Sperre aufheben" :text="`${account.name} kann sich danach sofort wieder anmelden.`" :disabled="busy" @confirm="save('Sperre aufgehoben', { bannedUntil: undefined, banReason: undefined })">Sperre aufheben</ConfirmButton>
      </div>
    </template>
  </form>
</template>
