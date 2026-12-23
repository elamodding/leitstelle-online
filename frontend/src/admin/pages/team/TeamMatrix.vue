<script setup lang="ts">
import { reactive, ref } from 'vue'
import { adminApi } from '../../api'
import { ROLE_LABEL, useAdmin } from '../../store'
import type { Permission, Role, Team } from '../../types'

const props = defineProps<{ team: Team; reload: () => Promise<void> }>()
const admin = useAdmin()
/** Die Rechte des Owners sind fest. */
const ROLES: Role[] = ['ADMIN', 'MODERATOR', 'CONTENT_EDITOR', 'SUPPORT']
/** Ungespeicherte Auswahl je Rolle, bleibt beim Speichern anderer Rollen erhalten. */
const drafts = reactive<Partial<Record<Role, Permission[]>>>({})
const busy = ref(false)
const chosen = (role: Role) => drafts[role] ?? props.team.roles[role] ?? []

function toggle(role: Role, permission: Permission) {
  const current = chosen(role)
  drafts[role] = current.includes(permission) ? current.filter((p) => p !== permission) : [...current, permission]
}

async function save(role: Role) {
  busy.value = true
  if (await admin.run(`Rechte gespeichert: ${ROLE_LABEL[role]}`, () => adminApi.savePermissions(role, chosen(role)))) {
    await props.reload()
    delete drafts[role]
  }
  busy.value = false
}
</script>

<template>
  <h2>Rechte je Rolle</h2>
  <p class="muted">Speichern meldet alle Mitglieder der Rolle ab.</p>
  <div class="scroll">
    <table class="table">
      <thead>
        <tr><th>Recht</th><th v-for="role in ROLES" :key="role">{{ ROLE_LABEL[role] }}</th><th>{{ ROLE_LABEL.OWNER }}</th></tr>
      </thead>
      <tbody>
        <tr v-for="permission in team.permissions" :key="permission.key">
          <td>{{ permission.label }}</td>
          <td v-for="role in ROLES" :key="role">
            <input type="checkbox" :checked="chosen(role).includes(permission.key)" :aria-label="`${ROLE_LABEL[role]}: ${permission.label}`" @change="toggle(role, permission.key)" />
          </td>
          <td><input type="checkbox" checked disabled :aria-label="`${ROLE_LABEL.OWNER}: ${permission.label}`" /></td>
        </tr>
        <tr>
          <td />
          <td v-for="role in ROLES" :key="role">
            <button type="button" class="btn btn-small" :disabled="busy || !drafts[role]" :aria-label="`${ROLE_LABEL[role]} speichern`" @click="save(role)">Speichern</button>
          </td>
          <td />
        </tr>
      </tbody>
    </table>
  </div>
</template>
