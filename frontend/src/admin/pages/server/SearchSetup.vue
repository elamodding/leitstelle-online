<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import FormatField from '@/components/FormatField.vue'
import { adminApi } from '../../api'
import { useAdmin } from '../../store'
import type { SiteState } from '../../types'

/** Wie das Spiel bei Google und in Vorschauen erscheint. */
const TITLE = 60
const DESCRIPTION = 160
const admin = useAdmin()
const state = ref<SiteState>()
const form = reactive<SiteState['content']>({ title: '', description: '', text: '', code: '', indexed: true })
const busy = ref(false)
const secure = computed(() => state.value?.url?.startsWith('https://') ?? false)
const cut = (text: string, max: number) => (text.length > max ? `${text.slice(0, max - 1).trimEnd()} …` : text)

function show(next: SiteState) {
  state.value = next
  Object.assign(form, next.content)
}
onMounted(async () => {
  const now = await admin.attempt(adminApi.site)
  if (now) show(now)
})
async function save() {
  busy.value = true
  const next = await admin.attempt(() => adminApi.saveSite({ ...form }))
  busy.value = false
  if (!next) return
  show(next)
  admin.notify('Gespeichert')
}
</script>

<template>
  <form v-if="state" class="boxes" @submit.prevent="save">
    <section class="box">
      <h2>So findet Google dein Spiel</h2>
      <label class="field">Titel <input v-model="form.title" class="input" required maxlength="120" /><small class="muted">{{ form.title.length }} Zeichen, Google zeigt etwa {{ TITLE }}</small></label>
      <label class="field">Beschreibung <textarea v-model="form.description" class="input" rows="3" required maxlength="320" /><small class="muted">{{ form.description.length }} Zeichen, Google zeigt etwa {{ DESCRIPTION }}</small></label>
      <div class="hit" aria-label="Vorschau des Suchergebnisses">
        <small>{{ state.url ?? 'https://deine-domain.de' }}</small>
        <strong>{{ cut(form.title, TITLE) }}</strong>
        <span>{{ cut(form.description, DESCRIPTION) }}</span>
      </div>
      <label class="check"><input v-model="form.indexed" type="checkbox" /> Suchmaschinen dürfen das Spiel aufnehmen</label>
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Speichern</button></div>
    </section>
    <section class="box">
      <h2>Bei Google anmelden</h2>
      <p v-if="!state.url" class="note">Das Spiel kennt seine Adresse noch nicht. Richte sie unter „Domain und HTTPS“ ein oder trage sie unter „Discord“ als Adresse des Spiels ein.</p>
      <p v-else-if="!secure" class="note">Dein Spiel läuft ohne HTTPS. Browser warnen dann, und Google bevorzugt sichere Seiten. Einrichten kannst du es unter „Domain und HTTPS“.</p>
      <ol>
        <li>Öffne die <a class="link" href="https://search.google.com/search-console" target="_blank" rel="noopener noreferrer">Google Search Console</a> und melde dich mit deinem Google-Konto an. Das ist kostenlos.</li>
        <li>Wähle „URL-Präfix“ und gib <strong>{{ state.url ? `${state.url}/` : 'die Adresse deines Spiels' }}</strong> ein.</li>
        <li>Wähle als Bestätigung „HTML-Tag“, kopiere ihn hierher und speichere:
          <input v-model="form.code" class="input" maxlength="400" autocomplete="off" aria-label="HTML-Tag oder Code von Google" placeholder="&lt;meta name=&quot;google-site-verification&quot; …" />
          <button class="btn btn-small" :disabled="busy">Speichern</button>
        </li>
        <li>Drücke in der Search Console auf „Bestätigen“.</li>
        <li>Öffne dort „Sitemaps“, gib <strong>sitemap.xml</strong> ein und sende es ab.</li>
        <li>Gib oben im Suchfeld die Adresse deines Spiels ein und drücke „Indexierung beantragen“.</li>
      </ol>
      <p class="muted">Bis das Spiel in der Suche auftaucht, dauert es meist ein paar Tage bis wenige Wochen. Welchen Platz es bekommt, entscheidet Google. Es hilft, wenn andere Seiten auf dein Spiel verlinken, zum Beispiel deine Profile auf TikTok, Instagram und Discord.</p>
      <p v-if="state.url">Ansehen: <a class="link" :href="`${state.url}/neuigkeiten`" target="_blank" rel="noopener">Neuigkeiten</a>, <a class="link" :href="`${state.url}/sitemap.xml`" target="_blank" rel="noopener">Sitemap</a>, <a class="link" :href="`${state.url}/robots.txt`" target="_blank" rel="noopener">robots.txt</a></p>
    </section>
    <section class="box wide">
      <h2>Text auf der Startseite</h2>
      <p class="muted">Er steht unter der Anmeldung und ist das, was Google liest. Schreibe so, wie Leute suchen, und bleib bei dem, was dein Spiel wirklich kann.</p>
      <FormatField v-model="form.text" label="Text" :rows="18" :maxlength="10000" />
      <div class="actions"><button class="btn btn-primary" :disabled="busy">Speichern</button></div>
    </section>
  </form>
</template>

<style scoped>
ol { margin: 0; padding-left: 20px; display: grid; gap: 8px; }
.note { color: var(--fms-3); }
.hit { display: grid; gap: 2px; padding: 12px 14px; border: 1px solid var(--line); border-radius: var(--radius); }
.hit strong { font-size: 17px; }
.wide { grid-column: 1 / -1; }
</style>
