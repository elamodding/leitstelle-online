<script setup lang="ts">
import { computed, ref } from 'vue'
import { type SettingsTab, useGame } from '@/game'
import { api } from '@/lib/api'
import { motionOn, setMotion } from '@/lib/motion'
import { notices, setNotices, supported } from '@/lib/desktop'
import { secondMode, secondRole, setSecondMode, type SecondMode } from '@/lib/second'
import { useSecond } from '@/second'
import { chosenQuality, isLean } from '@/lib/quality'
import { decoration, snow } from '@/lib/season'
import type { PlayerSettings } from '@/lib/types'
import BaseDialog from './BaseDialog.vue'
import AccountBox from './AccountBox.vue'
import DeviceData from './DeviceData.vue'
import DeckBox from './DeckBox.vue'
import DiscordLink from './DiscordLink.vue'
import LegalLinks from './LegalLinks.vue'
import NewsletterBox from './NewsletterBox.vue'
import PhoneVoice from './PhoneVoice.vue'
import QualityFields from './QualityFields.vue'
import SettingSwitch from './SettingSwitch.vue'
import UiIcon from './UiIcon.vue'
import VolumeFields from './VolumeFields.vue'
import PlayStyleFields from './PlayStyleFields.vue'

/** Alle Einstellungen, nach Bereichen getrennt. Jede Änderung gilt sofort, ein „Speichern“ gibt es nicht. */
const props = defineProps<{ tab?: SettingsTab }>()
const emit = defineEmits<{ close: [] }>()
const game = useGame()
const second = useSecond()

const DEVICE = 'Gilt sofort und nur auf diesem Gerät.'
const ACCOUNT = 'Gilt sofort und auf allen deinen Geräten.'
const TABS: { key: SettingsTab; label: string; icon: InstanceType<typeof UiIcon>['$props']['name']; note: string }[] = [
  { key: 'play', label: 'Spielweise', icon: 'missions', note: ACCOUNT },
  { key: 'view', label: 'Karte und Grafik', icon: 'map', note: DEVICE },
  { key: 'sound', label: 'Ton und Stimmen', icon: 'sound', note: DEVICE },
  { key: 'deck', label: 'Stream Deck', icon: 'deck', note: 'Das Spiel mit den Tasten eines Stream Decks bedienen.' },
  { key: 'names', label: 'Funkrufnamen', icon: 'radio', note: ACCOUNT },
  { key: 'community', label: 'Gemeinschaft', icon: 'people', note: ACCOUNT },
  { key: 'account', label: 'Konto', icon: 'person', note: 'E-Mail-Adresse, Anmeldung, Newsletter, Discord und technische Daten.' },
]
const tab = ref<SettingsTab>(props.tab ?? 'play')
const current = computed(() => TABS.find((t) => t.key === tab.value)!)

const settings = computed(() => game.me?.settings)
const busy = ref(false)
/** Hat das Speichern nicht geklappt, zeigen die Felder nach dem Neuzeichnen wieder den echten Stand. */
const redraw = ref(0)
async function change(next: Partial<PlayerSettings>) {
  if (!(await game.changeSettings(next))) redraw.value++
}
const field = <K extends keyof PlayerSettings>(key: K, fallback: PlayerSettings[K]) => computed<PlayerSettings[K]>({
  get: () => settings.value?.[key] ?? fallback,
  set: (value) => void change({ [key]: value } as Partial<PlayerSettings>),
})
const calls = field('calls', 'SOME')
const reports = field('situationReports', false)
const scheme = field('callsignScheme', '')

const motion = ref(motionOn())
function changeMotion(on: boolean) {
  motion.value = on
  setMotion(on)
}

/** Die Auswahl ist der Klick, den der Browser für ein neues Fenster verlangt. */
function changeSecond(mode: SecondMode) {
  setSecondMode(mode)
  if (mode === 'off') second.close()
  else void second.open()
}

/** Mit bestätigter Adresse lässt sich der Newsletter sofort abonnieren. */
const confirmed = ref(0)

async function toggleNotices(on: boolean) {
  if (await setNotices(on)) return
  redraw.value++
  game.toast('Dein Browser erlaubt für diese Seite keine Hinweise. Ändern kannst du das in den Einstellungen des Browsers.', 'error')
}

async function renumber(all: boolean) {
  if (!confirm(all
    ? 'Alle Fahrzeuge neu benennen, auch die mit einem Namen von dir? Deine eigenen Namen sind dann weg.'
    : 'Alle Fahrzeuge nach den Regeln des Bundeslands neu benennen? Namen, die du selbst geschrieben hast, bleiben.')) return
  busy.value = true
  const result = await game.attempt(() => api.renumberCallsigns(all))
  busy.value = false
  if (result) game.toast(result.changed ? `${result.changed} ${result.changed === 1 ? 'Fahrzeug heißt' : 'Fahrzeuge heißen'} jetzt anders` : 'Alle Namen passen schon', 'success')
}
</script>

<template>
  <BaseDialog class="settings" title="Einstellungen" @close="emit('close')">
    <div class="layout">
      <nav class="tabs" role="tablist" aria-label="Bereiche der Einstellungen">
        <button v-for="t in TABS" :key="t.key" type="button" role="tab" :aria-selected="tab === t.key" @click="tab = t.key"><UiIcon :name="t.icon" :size="18" /><span>{{ t.label }}</span></button>
      </nav>
      <div :key="`${tab}-${redraw}`" class="page" role="tabpanel" :aria-label="current.label">
        <header><h3>{{ current.label }}</h3><p class="muted">{{ current.note }}</p></header>

        <template v-if="tab === 'play' && settings">
          <PlayStyleFields v-model:calls="calls" v-model:reports="reports" />
          <section>
            <h4>Bedienung</h4>
            <SettingSwitch :on="settings.simple" label="Einfache Ansicht" hint="Zeigt nur, was du für den Alltag brauchst. Der Rest steckt im Menü unter „Mehr“." @change="change({ simple: $event })" />
            <SettingSwitch :on="settings.autoTransport" label="Ohne Rückfrage ins Krankenhaus" hint="Leichtverletzte und Krankentransporte fahren ohne Sprechwunsch ins nächste passende Krankenhaus." @change="change({ autoTransport: $event })" />
            <SettingSwitch v-if="game.has('fireWatch')" :on="settings.fireWatch" label="Nach größeren Bränden Brandwache stellen" hint="Ein Löschfahrzeug bleibt noch eine Weile vor Ort. Im Einsatzfenster kannst du es für jeden Brand einzeln anders einstellen." @change="change({ fireWatch: $event })" />
            <SettingSwitch :on="game.closeAfterAlarm" label="Alarmierungsfenster nach dem Alarmieren schließen" hint="Nur auf diesem Gerät. Sonst bleibt es offen und du siehst gleich, wer unterwegs ist." @change="game.toggleCloseAfterAlarm" />
            <SettingSwitch v-if="game.has('stationCover')" :on="game.coverHints" label="Leere Wachen melden" hint="Nur auf diesem Gerät. Sind alle Fahrzeuge einer Wache im Einsatz, schlägt das Spiel eins aus der Nachbarschaft vor, das sich dort bereitstellt." @change="game.toggleCoverHints" />
          </section>
        </template>

        <template v-else-if="tab === 'view'">
          <section>
            <h4>Karte</h4>
            <SettingSwitch :on="game.darkMap" label="Dunkle Karte" @change="game.darkMap = $event" />
            <SettingSwitch v-if="game.has('map3d')" :on="game.deepMap" label="3D-Karte" hint="Mit Gebäuden, Bergen und Tälern. Braucht mehr Leistung als die normale Karte." @change="game.deepMap = $event" />
            <SettingSwitch :on="game.largeVehicles" label="Größere Fahrzeuge" hint="So triffst du sie leichter. Dafür wirken sie langsamer, als sie fahren." @change="game.largeVehicles = $event" />
          </section>
          <QualityFields @close="emit('close')" />
          <section>
            <h4>Bewegung und Deko</h4>
            <SettingSwitch :on="motion" label="Animationen" :hint="isLean ? 'Mit der sparsamen Grafik sind sie immer aus.' : undefined" @change="changeMotion" />
            <SettingSwitch v-if="game.holiday?.decoration" :on="decoration.on.value" label="Deko an Feiertagen und im Winter" :hint="isLean ? 'Mit der Grafik „Sparsam“ bleibt sie aus.' : undefined" @change="decoration.set" />
            <SettingSwitch v-if="game.holiday?.falling" :on="snow.on.value" label="Schneeflocken, Feuerwerk und Ähnliches" :hint="chosenQuality !== 'high' ? 'Zu sehen nur mit der Grafik „Hoch“.' : !motion ? 'Zu sehen nur, wenn auch Animationen an sind.' : undefined" @change="snow.set" />
          </section>
          <section v-if="second.available && !secondRole" class="no-phone">
            <h4>Zweiter Monitor</h4>
            <select class="input" aria-label="Zweiter Monitor" :value="secondMode" @change="changeSecond(($event.target as HTMLSelectElement).value as SecondMode)">
              <option value="off">Alles in einem Fenster</option>
              <option value="map">Karte im zweiten Fenster</option>
              <option value="lists">Einsätze, Wachen, Funk und Chat im zweiten Fenster</option>
            </select>
            <small class="muted">Nach der Auswahl geht das zweite Fenster gleich auf. Später öffnest du es links unter „Einstellungen“ → „Zweites Fenster“. Fragt dein Browser nach den Bildschirmen oder nach Pop-ups, erlaube es. Schließt du es, zeigt dieses hier wieder alles.</small>
            <p v-if="secondMode !== 'off'"><button type="button" class="btn btn-small" @click="second.open">{{ second.other ? 'Zweites Fenster zeigen' : 'Zweites Fenster öffnen' }}</button> <span class="muted">{{ second.other ? 'Es ist offen und verbunden.' : 'Es ist gerade zu.' }}</span></p>
          </section>
        </template>

        <template v-else-if="tab === 'sound'">
          <section>
            <h4>Hinweistöne</h4>
            <SettingSwitch :on="game.sound" label="Neue Einsätze und Notrufe" @change="game.toggleSound" />
            <SettingSwitch :on="game.requestSound" label="Neue Sprechwünsche" @change="game.toggleRequestSound" />
            <SettingSwitch :on="game.chatSound" label="Neue Chatnachrichten" @change="game.toggleChatSound" />
            <SettingSwitch v-if="supported" :on="notices" label="Hinweise des Browsers im Hintergrund" hint="Bei neuen Einsätzen, Notrufen, Sprechwünschen und wenn dir jemand schreibt." @change="toggleNotices" />
          </section>
          <section v-if="game.has('radioVoice') || game.has('phoneVoice')">
            <h4>Stimmen</h4>
            <SettingSwitch v-if="game.has('radioVoice')" :on="game.voice" label="Funk mit Stimme" hint="Angenommene Sprechwünsche hörst du. Orte, Rufnamen und Fahrzeuge werden nicht gesprochen, sie stehen im Text." @change="game.toggleVoice" />
            <SettingSwitch v-if="game.has('radioVoice') && game.voice" :on="game.ambience" label="Hintergrundgeräusche im Funk" hint="Feuer, Pumpen, Verkehr oder das Horn eines Fahrzeugs, das gleich eintrifft." @change="game.toggleAmbience" />
            <SettingSwitch
              v-if="game.has('phoneVoice')" :on="game.phoneVoice" label="Telefon mit Stimme"
              :hint="game.has('realVoices') ? 'Bei Notrufen und Einzelrufen. Der Server lässt die Sätze von ElevenLabs sprechen, dein Name ist nicht dabei. Klappt das nicht, liest dein Gerät vor.' : 'Bei Notrufen und Einzelrufen. Wie echt es klingt, hängt von den Stimmen deines Geräts ab.'" @change="game.togglePhoneVoice"
            />
            <PhoneVoice settings />
          </section>
          <VolumeFields />
        </template>

        <template v-else-if="tab === 'names' && settings">
          <section>
            <h4>Neue Fahrzeuge</h4>
            <select v-model="scheme" class="input" aria-label="Regeln für die Funkrufnamen">
              <option value="">Nach dem Bundesland der Wache</option>
              <option v-for="s in game.world.callsignSchemes" :key="s.key" :value="s.key">{{ s.name }}</option>
            </select>
            <small class="muted">Nach diesen Regeln bekommen neue Fahrzeuge ihren Namen. In den Fahrzeugdetails kannst du jeden Namen selbst ändern.</small>
          </section>
          <section>
            <h4>Vorhandene Fahrzeuge</h4>
            <small class="muted">Sie behalten ihren Namen, bis du sie hier neu benennst.</small>
            <div class="renumber">
              <button type="button" class="btn btn-small" :disabled="busy" @click="renumber(false)">Vorhandene Fahrzeuge umbenennen</button>
              <button type="button" class="btn btn-small" :disabled="busy" @click="renumber(true)">Auch meine eigenen Namen ersetzen</button>
            </div>
          </section>
        </template>

        <section v-else-if="tab === 'community' && settings">
          <SettingSwitch :on="settings.allianceRadio" label="Funk der Verbundsmitglieder mithören" @change="game.toggleAllianceRadio().then(() => redraw++)" />
          <SettingSwitch v-if="game.alliance" :on="settings.leaderRadio ?? true" label="Verbandsleitung darf meine Sprechwünsche beantworten" hint="Dann stehen deine Fahrzeuge nicht herum, wenn du gerade nicht da bist. Wer das darf, legt der Verband bei den Rängen fest." @change="change({ leaderRadio: $event })" />
          <SettingSwitch v-if="game.has('graphicPacks')" :on="settings.foreignDesigns" label="Grafiken der Verbundsmitglieder zeigen" hint="Symbole, Banner und Fahrzeugbilder, die andere gestaltet haben." @change="change({ foreignDesigns: $event })" />
          <SettingSwitch v-if="game.has('onlineList')" :on="settings.showOnline ?? true" label="Anderen zeigen, dass ich online bin" hint="Sonst zählst du unter „Gemeinschaft“ → „Online“ mit, dein Name steht aber nicht da." @change="change({ showOnline: $event })" />
        </section>

        <DeckBox v-else-if="tab === 'deck'" />

        <div v-else-if="tab === 'account'" class="account-tab">
          <AccountBox @confirmed="confirmed++" />
          <NewsletterBox :key="confirmed" />
          <DiscordLink />
          <!-- Während einer Social-Media-Sitzung beträfe der Schalter nur das Konto auf Zeit. -->
          <DeviceData v-if="!game.me?.session" />
          <p class="legal"><LegalLinks /></p>
        </div>
      </div>
    </div>
  </BaseDialog>
</template>

<style scoped>
@media (min-width: 601px) and (min-height: 501px) { .settings { width: min(920px, 95vw); } }
.layout { display: grid; grid-template-columns: 210px minmax(0, 1fr); height: min(620px, 80vh); }
.tabs { display: grid; align-content: start; gap: 2px; padding: 12px 8px; background: var(--surface-2); border-right: 1px solid var(--line); }
.tabs button { display: flex; align-items: center; gap: 10px; padding: 10px 12px; background: none; border: 0; border-left: 3px solid transparent; border-radius: 0 var(--radius) var(--radius) 0; color: var(--text-muted); text-align: left; }
.tabs button:hover { background: var(--surface-3); color: #fff; }
.tabs [aria-selected='true'] { border-color: var(--brand-red); background: var(--surface-3); color: #fff; font-weight: 600; }
.page { display: grid; align-content: start; gap: 22px; padding: 18px 20px 24px; overflow-y: auto; }
.page > header p { margin: 2px 0 0; }
section { display: grid; gap: 0; }
h4 { margin: 0 0 4px; color: var(--text-muted); font: 600 15px var(--font-head); }
section > small { margin-top: 6px; }
section > p { margin: 10px 0 0; }
.page :deep(fieldset) { margin: 0; padding: 0; border: 0; }
.page :deep(legend) { margin-bottom: 8px; padding: 0; color: var(--text-muted); font: 600 15px var(--font-head); }
.renumber { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 10px; }
.account-tab { display: grid; }
.legal { display: flex; gap: 20px; margin: 16px 0 0; }
.legal:empty { display: none; }
.legal :deep(a) { color: var(--text-muted); }
.account-tab :deep(section) { margin: 0; }
.account-tab :deep(section:first-child) { padding-top: 0; border-top: 0; }
@media (max-width: 767px) {
  .no-phone { display: none; }
  .layout { grid-template-columns: minmax(0, 1fr); align-content: start; height: auto; min-height: 72vh; }
  .page { overflow-y: visible; }
  .tabs { position: sticky; z-index: 2; top: 0; grid-template-columns: repeat(3, minmax(0, 1fr)); padding: 6px; border-right: 0; border-bottom: 1px solid var(--line); }
  .tabs button { flex-direction: column; gap: 3px; padding: 7px 4px 6px; border-left: 0; border-bottom: 3px solid transparent; border-radius: var(--radius) var(--radius) 0 0; font-size: 13px; line-height: 1.15; text-align: center; }
}
</style>
