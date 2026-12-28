<script setup lang="ts">
import { ref, watch } from 'vue'
import { useGame } from '@/game'
import { api } from '@/lib/api'
import { motionOn, setMotion } from '@/lib/motion'
import { notices, setNotices, supported } from '@/lib/desktop'
import { secondMode, secondRole, setSecondMode, type SecondMode } from '@/lib/second'
import { useSecond } from '@/second'
import { chosenQuality } from '@/lib/quality'
import { decoration, snow } from '@/lib/season'
import BaseDialog from './BaseDialog.vue'
import AccountBox from './AccountBox.vue'
import DiscordLink from './DiscordLink.vue'
import NewsletterBox from './NewsletterBox.vue'
import PhoneVoice from './PhoneVoice.vue'
import QualityFields from './QualityFields.vue'
import VolumeFields from './VolumeFields.vue'
import PlayStyleFields from './PlayStyleFields.vue'

const emit = defineEmits<{ close: [] }>()
const game = useGame()
const second = useSecond()

/** Die Auswahl ist der Klick, den der Browser für ein neues Fenster verlangt. */
function changeSecond(mode: SecondMode) {
  setSecondMode(mode)
  if (mode === 'off') second.close()
  else void second.open()
}

/** Mit bestätigter Adresse lässt sich der Newsletter sofort abonnieren. */
const confirmed = ref(0)
const scheme = ref(game.me?.settings.callsignScheme ?? '')
const allianceRadio = ref(game.me?.settings.allianceRadio ?? true)
const calls = ref(game.me?.settings.calls ?? 'SOME')
const reports = ref(game.me?.settings.situationReports ?? false)
const leaderRadio = ref(game.me?.settings.leaderRadio ?? true)
const autoTransport = ref(game.me?.settings.autoTransport ?? false)
const foreignDesigns = ref(game.me?.settings.foreignDesigns ?? true)
const showOnline = ref(game.me?.settings.showOnline ?? true)
const simple = ref(game.me?.settings.simple ?? false)
/** Gilt sofort und nur auf diesem Gerät. */
const motion = ref(motionOn())
watch(motion, setMotion)
const busy = ref(false)

async function toggleNotices(event: Event) {
  const box = event.target as HTMLInputElement
  if (!(await setNotices(box.checked))) {
    box.checked = notices.value
    game.toast('Dein Browser erlaubt für diese Seite keine Hinweise. Ändern kannst du das in den Einstellungen des Browsers.', 'error')
  }
}

/** Nimmt gleich das hier gewählte Bundesland, sonst wunderte man sich über die alten Namen. */
async function renumber(all: boolean) {
  if (!confirm(all
    ? 'Alle Fahrzeuge neu benennen, auch die mit einem Namen von dir? Deine eigenen Namen sind dann weg.'
    : 'Alle Fahrzeuge nach den Regeln des Bundeslands neu benennen? Namen, die du selbst geschrieben hast, bleiben.')) return
  busy.value = true
  const result = await game.attempt(async () => {
    if (scheme.value !== game.me?.settings.callsignScheme) await game.saveSettings({ callsignScheme: scheme.value })
    return api.renumberCallsigns(all)
  })
  busy.value = false
  if (result) game.toast(result.changed ? `${result.changed} ${result.changed === 1 ? 'Fahrzeug heißt' : 'Fahrzeuge heißen'} jetzt anders` : 'Alle Namen passen schon', 'success')
}

async function save() {
  const settings = game.me?.settings
  if (!settings) return
  const radioChanged = allianceRadio.value !== settings.allianceRadio
  busy.value = true
  const profile = await game.attempt(async () => {
    // Der Funk braucht danach einen neuen Stand, das übernimmt der Schalter im Spiel.
    if (radioChanged) await game.toggleAllianceRadio()
    return game.saveSettings({ allianceRadio: allianceRadio.value, calls: calls.value, situationReports: reports.value, autoTransport: autoTransport.value, leaderRadio: leaderRadio.value, showOnline: showOnline.value, simple: simple.value, callsignScheme: scheme.value, foreignDesigns: foreignDesigns.value })
  })
  busy.value = false
  if (!profile) return
  game.toast('Einstellungen gespeichert', 'success')
  emit('close')
}
</script>

<template>
  <BaseDialog title="Einstellungen" @close="emit('close')">
    <form id="settings" class="form" @submit.prevent="save">
      <label class="check"><input v-model="simple" type="checkbox" /><span>Einfache Ansicht <small class="muted">Zeigt nur, was du für den Alltag brauchst. Der Rest steckt im Menü unter „Mehr“.</small></span></label>
      <QualityFields />
      <label class="check"><input v-model="motion" type="checkbox" /> <span>Animationen zeigen (nur auf diesem Gerät) <small v-if="chosenQuality === 'low'" class="muted">Mit der sparsamen Grafik sind sie immer aus.</small></span></label>
      <label v-if="game.holiday?.decoration" class="check"><input type="checkbox" :checked="decoration.on.value" @change="decoration.set(!decoration.on.value)" /> <span>Deko an Feiertagen und im Winter zeigen (nur auf diesem Gerät) <small v-if="chosenQuality === 'low'" class="muted">Mit der Grafik „Sparsam“ bleibt sie aus.</small></span></label>
      <label v-if="game.holiday?.falling" class="check"><input type="checkbox" :checked="snow.on.value" @change="snow.set(!snow.on.value)" /><span>Schneeflocken, Feuerwerk und Ähnliches zeigen (nur auf diesem Gerät) <small v-if="chosenQuality !== 'high'" class="muted">Zu sehen nur mit der Grafik „Hoch“.</small><small v-else-if="!motion" class="muted">Zu sehen nur, wenn auch Animationen an sind.</small></span></label>
      <label class="check"><input type="checkbox" :checked="game.closeAfterAlarm" @change="game.toggleCloseAfterAlarm" /><span>Alarmierungsfenster nach dem Alarmieren schließen (nur auf diesem Gerät) <small class="muted">Sonst bleibt es offen und du siehst gleich, wer unterwegs ist.</small></span></label>
      <label>Funkrufnamen für neue Fahrzeuge
        <select v-model="scheme" class="input">
          <option value="">Nach dem Bundesland der Wache</option>
          <option v-for="s in game.world.callsignSchemes" :key="s.key" :value="s.key">{{ s.name }}</option>
        </select>
        <small class="muted">Vorhandene Fahrzeuge behalten ihren Namen, bis du sie hier neu benennst. In den Fahrzeugdetails kannst du jeden Namen selbst ändern.</small>
      </label>
      <div class="renumber">
        <button type="button" class="btn btn-small" :disabled="busy" @click="renumber(false)">Vorhandene Fahrzeuge umbenennen</button>
        <button type="button" class="btn btn-small" :disabled="busy" @click="renumber(true)">Auch meine eigenen Namen ersetzen</button>
      </div>
      <label class="check"><input v-model="allianceRadio" type="checkbox" /> Funk der Verbundsmitglieder mithören</label>
      <label v-if="game.alliance" class="check"><input v-model="leaderRadio" type="checkbox" /><span>Die Verbandsleitung darf meine Sprechwünsche beantworten <small class="muted">Dann stehen deine Fahrzeuge nicht herum, wenn du gerade nicht da bist. Wer das darf, legt der Verband bei den Rängen fest.</small></span></label>
      <label v-if="game.has('graphicPacks')" class="check"><input v-model="foreignDesigns" type="checkbox" /> Symbole, Banner und Fahrzeugbilder der Verbundsmitglieder zeigen</label>
      <PlayStyleFields v-model:calls="calls" v-model:reports="reports" />
      <label class="check"><input v-model="autoTransport" type="checkbox" /> Leichtverletzte und Krankentransporte fahren ohne Sprechwunsch ins nächste passende Krankenhaus</label>
      <label v-if="game.has('onlineList')" class="check"><input v-model="showOnline" type="checkbox" /><span>Anderen zeigen, dass ich online bin <small class="muted">Sonst zählst du unter „Übersicht“ → „Online“ mit, dein Name steht aber nicht da.</small></span></label>
      <label class="check"><input type="checkbox" :checked="game.sound" @change="game.toggleSound" /> Ton bei neuen Einsätzen und Notrufen (nur auf diesem Gerät)</label>
      <label class="check"><input type="checkbox" :checked="game.requestSound" @change="game.toggleRequestSound" /> Ton bei neuen Sprechwünschen (nur auf diesem Gerät)</label>
      <label class="check"><input type="checkbox" :checked="game.chatSound" @change="game.toggleChatSound" /> Ton bei neuen Chatnachrichten (nur auf diesem Gerät)</label>
      <VolumeFields />
      <label v-if="supported" class="check"><input type="checkbox" :checked="notices" @change="toggleNotices" /><span>Hinweise des Browsers, wenn das Spiel im Hintergrund ist (nur auf diesem Gerät) <small class="muted">Bei neuen Einsätzen, Notrufen, Sprechwünschen und wenn dir jemand schreibt.</small></span></label>
      <label class="check"><input v-model="game.darkMap" type="checkbox" /> Dunkle Karte (nur auf diesem Gerät)</label>
      <label v-if="game.has('map3d')" class="check"><input v-model="game.deepMap" type="checkbox" /><span>3D-Karte (nur auf diesem Gerät) <small class="muted">Mit Gebäuden, Bergen und Tälern. Braucht mehr Leistung als die normale Karte.</small></span></label>
      <label class="check"><input v-model="game.largeVehicles" type="checkbox" /><span>Fahrzeuge auf der Karte größer zeichnen (nur auf diesem Gerät) <small class="muted">So triffst du sie leichter. Dafür wirken sie langsamer, als sie fahren.</small></span></label>
      <label v-if="second.available && !secondRole" class="no-phone">Zweiter Monitor (nur auf diesem Gerät)
        <select class="input" :value="secondMode" @change="changeSecond(($event.target as HTMLSelectElement).value as SecondMode)">
          <option value="off">Alles in einem Fenster</option>
          <option value="map">Karte im zweiten Fenster</option>
          <option value="lists">Einsätze, Wachen, Funk und Chat im zweiten Fenster</option>
        </select>
        <small class="muted">Nach der Auswahl geht das zweite Fenster gleich auf. Später öffnest du es links unter „Einstellungen“ → „Zweites Fenster“. Fragt dein Browser nach den Bildschirmen oder nach Pop-ups, erlaube es. Schließt du es, zeigt dieses hier wieder alles.</small>
      </label>
      <p v-if="second.available && !secondRole && secondMode !== 'off'" class="no-phone second"><button type="button" class="btn btn-small" @click="second.open">{{ second.other ? 'Zweites Fenster zeigen' : 'Zweites Fenster öffnen' }}</button> <span class="muted">{{ second.other ? 'Es ist offen und verbunden.' : 'Es ist gerade zu.' }}</span></p>
      <label v-if="game.has('radioVoice')" class="check"><input type="checkbox" :checked="game.voice" @change="game.toggleVoice" /><span>Angenommene Sprechwünsche mit Stimme hören (nur auf diesem Gerät) <small class="muted">Orte, Rufnamen und Fahrzeuge werden nicht gesprochen, sie stehen im Text.</small></span></label>
      <label v-if="game.has('phoneVoice')" class="check"><input type="checkbox" :checked="game.phoneVoice" @change="game.togglePhoneVoice" /><span>Anrufer und Besatzungen am Telefon sprechen lassen (nur auf diesem Gerät) <small class="muted">{{ game.has('realVoices') ? 'Bei Notrufen und Einzelrufen. Der Server lässt die Sätze von ElevenLabs sprechen, dein Name ist nicht dabei. Klappt das nicht, liest dein Gerät vor.' : 'Bei Notrufen und Einzelrufen. Wie echt es klingt, hängt von den Stimmen deines Geräts ab.' }}</small></span></label>
      <PhoneVoice settings />
      <label v-if="game.has('radioVoice') && game.voice" class="check"><input type="checkbox" :checked="game.ambience" @change="game.toggleAmbience" /><span>Hintergrundgeräusche im Funk (nur auf diesem Gerät) <small class="muted">Feuer, Pumpen, Verkehr oder das Horn eines Fahrzeugs, das gleich eintrifft.</small></span></label>
    </form>
    <AccountBox @confirmed="confirmed++" />
    <NewsletterBox :key="confirmed" />
    <DiscordLink />
    <template #footer><button class="btn btn-primary" form="settings" :disabled="busy">Speichern</button></template>
  </BaseDialog>
</template>

<style scoped>
.renumber { display: flex; flex-wrap: wrap; gap: 6px; }
@media (max-width: 767px) { .no-phone { display: none !important; } }
.form { display: grid; gap: 14px; padding: 16px; }
.form > label:not(.check) { display: grid; gap: 5px; }
.check { display: flex; align-items: center; gap: 8px; }
.check small { display: block; }
</style>
