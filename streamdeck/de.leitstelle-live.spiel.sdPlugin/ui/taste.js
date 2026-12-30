/** Einstellungen neben einer Taste. Den Schlüssel zum Spiel hat nur das Plugin selbst, hierher kommen bloß Namen und Listen. */
'use strict'

const ORGS = { '': 'Alle Organisationen', fire: 'Feuerwehr', ems: 'Rettungsdienst', police: 'Landespolizei', thw: 'Katastrophenschutz', water: 'Wasserrettung', mountain: 'Bergrettung', sea: 'Seenotrettung', bundeswehr: 'Bundeswehr', 'federal-police': 'Bundespolizei', customs: 'Zoll', eod: 'Kampfmittelräumdienst', towing: 'Abschleppdienst' }
const WINDOWS = { possible: 'Mögliche Einsätze', plans: 'Aufträge (Einsatzplanung)', patrols: 'Streifen und Übungen', aao: 'AAO bearbeiten', staffing: 'Wachenübersicht', centers: 'Leitstellen', clinics: 'Kliniken', bank: 'Bank', statistics: 'Statistik', quests: 'Missionen', rewards: 'Boni', boosters: 'Booster', alliance: 'Verbund', inbox: 'Postfach', friends: 'Freunde', online: 'Wer ist online?', help: 'Hilfe und Neuigkeiten', settings: 'Einstellungen' }
const mode = (label, choices) => [{ key: 'mode', label, choices }]
/** Felder je Taste. Die erste Auswahl gilt, solange nichts eingestellt ist. */
const FIELDS = {
  radio: mode('Transport', { open: 'Ich wähle das Ziel selbst', nearest: 'Gleich zum nächsten passenden Ziel' }),
  alarm: mode('Danach', { stay: 'wie im Spiel eingestellt', next: 'zum nächsten offenen Einsatz' }),
  browse: mode('Richtung', { next: 'nächster Einsatz', previous: 'voriger Einsatz' }),
  mission: mode('Aufgabe', { show: 'auf der Karte zeigen', share: 'für den Verbund freigeben', recall: 'Übrige Fahrzeuge heimschicken' }),
  zoom: mode('Richtung', { in: 'näher heran', out: 'weiter weg' }),
  window: [{ key: 'window', label: 'Fenster', choices: { '': 'Bitte wählen', ...WINDOWS } }],
  fleet: [
    { key: 'org', label: 'Organisation', choices: ORGS },
    { key: 'status', label: 'Zählen', choices: { free: 'frei (Status 1 und 2)', enroute: 'auf Anfahrt (Status 3)', scene: 'am Einsatz (Status 4)', request: 'mit Sprechwunsch (Status 5)', out: 'außer Dienst (Status 6)' } },
  ],
  preset: [{ key: 'preset', label: 'Vorlage', list: 'presets' }],
  vehicle: [{ key: 'vehicle', label: 'Fahrzeug', list: 'vehicles' }, ...mode('Drücken', { open: 'öffnet das Fahrzeug', show: 'zeigt es auf der Karte' })],
}
const HINTS = {
  suitable: 'Wirkt auf den Einsatz, der im Spiel gerade geöffnet ist.',
  preset: 'Wirkt auf den Einsatz, der im Spiel gerade geöffnet ist. Neue Vorlagen legst du im Spiel unter „AAO“ an.',
  alarm: 'Alarmiert, was im geöffneten Einsatz ausgewählt ist.',
}

const $ = (id) => document.getElementById(id)
let socket
let context
let action
let kind
let settings = {}
let options

const send = (event, payload) => socket.send(JSON.stringify({ event, context, action, ...(payload === undefined ? {} : { payload }) }))
const ask = (payload) => send('sendToPlugin', payload)

function change(next) {
  settings = { ...settings, ...next }
  send('setSettings', settings)
}

function option(value, text) {
  const element = document.createElement('option')
  element.value = value
  element.textContent = text
  return element
}
/** Vorlagen nach Ordner, Fahrzeuge nach Wache. */
function fill(select, field) {
  const chosen = settings[field.key] ?? ''
  if (field.choices) {
    select.replaceChildren(...Object.entries(field.choices).map(([value, text]) => option(value, text)))
    select.value = chosen in field.choices ? chosen : Object.keys(field.choices)[0]
    return
  }
  const entries = options?.[field.list]
  const name = settings[`${field.key}Name`]
  select.disabled = !entries
  select.replaceChildren(option('', entries ? (entries.length ? 'Bitte wählen' : 'Im Spiel noch nichts angelegt') : 'Wird geladen …'))
  const groups = new Map()
  for (const entry of entries ?? []) {
    const group = (field.list === 'presets' ? entry.folder : entry.station) || ''
    if (!groups.has(group)) {
      const element = document.createElement('optgroup')
      element.label = group || 'Ohne Ordner'
      groups.set(group, element)
    }
    groups.get(group).append(option(String(entry.id), field.list === 'presets' ? entry.name : `${entry.callsign} (${entry.type})`))
  }
  select.append(...groups.values())
  if (chosen && !entries?.some((e) => String(e.id) === chosen)) select.append(option(chosen, entries ? `${name ?? 'Auswahl'} (gibt es nicht mehr)` : name ?? 'Auswahl'))
  select.value = chosen
}
function drawFields() {
  const fields = FIELDS[kind] ?? []
  $('felder').replaceChildren(...fields.map((field) => {
    const label = document.createElement('label')
    const select = document.createElement('select')
    fill(select, field)
    select.addEventListener('change', () => {
      const next = { [field.key]: select.value }
      const entry = options?.[field.list]?.find((e) => String(e.id) === select.value)
      if (field.list) next[`${field.key}Name`] = entry ? entry.name ?? entry.callsign : ''
      if (field.list === 'presets') next.presetColor = entry?.color ?? ''
      change(next)
    })
    label.append(field.label, select)
    return label
  }))
}

let asked = false
function showError(text) {
  $('fehler').textContent = text
  $('fehler').hidden = !text
}
function showLink(state) {
  const paired = state.link !== 'new' && state.link !== 'ended'
  $('verbinden').hidden = paired
  $('verbunden').hidden = !paired
  $('felder').hidden = !paired || !FIELDS[kind]
  $('hinweis').hidden = !paired || !HINTS[kind]
  $('hinweis').textContent = HINTS[kind] ?? ''
  if (document.activeElement !== $('adresse')) $('adresse').value = state.address
  $('stand').textContent = state.link === 'offline' ? `Verbunden als ${state.player}. Gerade keine Verbindung: ${state.text}.` : `Verbunden als ${state.player}.`
  if (state.link === 'ended') showError('Die Verbindung gilt nicht mehr. Das passiert, wenn du sie im Spiel trennst oder dein Passwort änderst. Hol dir einen neuen Code.')
  if (paired && !options && !asked && FIELDS[kind]?.some((f) => f.list)) {
    asked = true
    ask({ type: 'options' })
    // Kam nichts an, fragt die nächste Meldung noch einmal.
    setTimeout(() => (asked = false), 10_000)
  }
}

function receive(message) {
  const { event, payload } = message
  if (event === 'didReceiveSettings') {
    settings = payload.settings
    drawFields()
  }
  if (event !== 'sendToPropertyInspector') return
  if (payload.type === 'state') showLink(payload)
  if (payload.type === 'options') {
    options = payload
    showError('')
    drawFields()
  }
  if (payload.type === 'error') showError(payload.text)
  $('verbinden-knopf').disabled = false
}

// Diese Funktion ruft die App „Stream Deck“ auf, sobald die Seite geladen ist.
window.connectElgatoStreamDeckSocket = (port, uuid, register, info, actionInfo) => {
  const about = JSON.parse(actionInfo)
  context = uuid
  action = about.action
  kind = action.split('.').at(-1)
  settings = about.payload.settings ?? {}
  socket = new WebSocket(`ws://127.0.0.1:${port}`)
  socket.onmessage = ({ data }) => receive(JSON.parse(data))
  socket.onopen = () => {
    socket.send(JSON.stringify({ event: register, uuid }))
    drawFields()
    ask({ type: 'state' })
  }
}
document.addEventListener('DOMContentLoaded', () => {
  $('felder').addEventListener('submit', (event) => event.preventDefault())
  $('code-form').addEventListener('submit', (event) => {
    event.preventDefault()
    showError('')
    options = undefined
    $('verbinden-knopf').disabled = true
    ask({ type: 'pair', address: $('adresse').value, code: $('code').value })
    $('code').value = ''
  })
  $('trennen').addEventListener('click', () => {
    showError('')
    options = undefined
    ask({ type: 'leave' })
  })
})
