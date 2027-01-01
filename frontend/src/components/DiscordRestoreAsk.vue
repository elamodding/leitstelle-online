<script setup lang="ts">
import { useDiscordLink } from '@/discordLink'
import BaseDialog from './BaseDialog.vue'

/** Fragt Verknüpfte, ob der Bot sie auf einen neuen Server holen darf. */
const emit = defineEmits<{ close: [] }>()
const { account, busy, login } = useDiscordLink(() => {})
</script>

<template>
  <BaseDialog title="Dürfen wir dich zurückholen?" @close="emit('close')">
    <div class="text">
      <p>Wird unser Discord-Server einmal angegriffen oder müssen wir umziehen, holt dich unser Bot mit deiner Erlaubnis auf den neuen Server. Du verlierst dann weder uns noch deinen Verbund und deine Rollen.</p>
      <p class="muted">Discord fragt dich das auf seiner eigenen Seite. Wir nutzen es nur für unseren Server. In den Einstellungen unter „Konto“ ziehst du die Erlaubnis jederzeit zurück.</p>
      <div class="buttons">
        <button class="btn btn-primary" :disabled="busy || !account?.login" @click="login">Auf Discord erlauben</button>
        <button class="btn btn-quiet" @click="emit('close')">Nicht jetzt</button>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
.text { display: grid; gap: 12px; padding: 16px 18px 18px; }
p { margin: 0; }
.buttons { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
