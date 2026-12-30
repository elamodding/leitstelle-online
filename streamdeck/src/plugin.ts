import { hostname } from 'node:os'
import streamDeck, { SingletonAction, type Action, type DialAction, type DialDownEvent, type DialRotateEvent, type KeyAction, type KeyDownEvent, type TouchTapEvent, type WillAppearEvent, type WillDisappearEvent } from '@elgato/streamdeck'
import { draw, image, symbol } from './face.ts'
import { DIALS, dialOf, faceOf, KEYS, pressable, type Press } from './keys.ts'
import { GameError, GameLink, type Account } from './link.ts'
import type { KeySettings } from './model.ts'

const ID = 'de.leitstelle-live.spiel'
const BLINK_MS = 700
/** So lange sammeln sich schnelle Drehungen, bevor sie zusammen hinausgehen. */
const TURN_MS = 120

interface Place {
  action: Action<KeySettings>
  name: string
  settings: KeySettings
  /** Zuletzt gezeichnet, damit nur Änderungen zum Gerät gehen. */
  shown?: string
}
const places = new Map<string, Place>()
let lit = true

const game = new GameLink(
  () => ({ visible: places.size > 0, vehicles: [...new Set([...places.values()].flatMap((p) => (p.name === 'vehicle' && p.settings.vehicle ? [p.settings.vehicle] : [])))] }),
  () => {
    paint()
    void tellInspector()
  },
)

function paint() {
  for (const place of places.values()) void paintOne(place)
}
async function paintOne(place: Place) {
  if (place.name in DIALS) {
    const face = dialOf(place.name, game.link)
    const text = JSON.stringify(face)
    if (place.shown === text) return
    place.shown = text
    await (place.action as DialAction<KeySettings>).setFeedback({ ...face, icon: image(symbol(face.icon, 48, '#e3121b')) }).catch(() => undefined)
    return
  }
  const svg = draw(faceOf(place.name, game.link, place.settings), lit)
  if (place.shown === svg) return
  place.shown = svg
  await (place.action as KeyAction<KeySettings>).setImage(image(svg)).catch(() => undefined)
}
setInterval(() => {
  lit = !lit
  for (const place of places.values()) if (place.name in KEYS && faceOf(place.name, game.link, place.settings).blink) void paintOne(place)
}, BLINK_MS)

async function send(press: Press | undefined, action: KeyAction<KeySettings> | DialAction<KeySettings>) {
  if (!pressable(press, game.link, game.fresh)) return action.showAlert()
  try {
    await game.press(press)
  } catch (error) {
    streamDeck.logger.warn(`Taste ${press.action}: ${error instanceof Error ? error.message : 'Fehler'}`)
    await action.showAlert()
    game.wake()
  }
}

/** Gemeinsames Verhalten aller Tasten und Drehregler. Was sie unterscheidet, steht in `keys.ts`. */
class GameAction extends SingletonAction<KeySettings> {
  override readonly manifestId: string
  private readonly name: string
  private turned = 0
  private turning: ReturnType<typeof setTimeout> | undefined

  constructor(name: string) {
    super()
    this.name = name
    this.manifestId = `${ID}.${name.toLowerCase()}`
  }

  override onWillAppear(ev: WillAppearEvent<KeySettings>) {
    const first = places.size === 0
    const place: Place = { action: ev.action as Action<KeySettings>, name: this.name, settings: ev.payload.settings }
    places.set(ev.action.id, place)
    void paintOne(place)
    if (first || this.name === 'vehicle') game.wake()
  }
  override onWillDisappear(ev: WillDisappearEvent<KeySettings>) {
    places.delete(ev.action.id)
  }
  override onDidReceiveSettings(ev: { action: { id: string }; payload: { settings: KeySettings } }) {
    const place = places.get(ev.action.id)
    if (!place) return
    place.settings = ev.payload.settings
    void paintOne(place)
    if (this.name === 'vehicle') game.wake()
  }
  override onKeyDown(ev: KeyDownEvent<KeySettings>) {
    return send(KEYS[this.name]?.press(ev.payload.settings), ev.action)
  }
  override onDialRotate(ev: DialRotateEvent<KeySettings>) {
    this.turned += ev.payload.ticks
    this.turning ??= setTimeout(() => {
      const ticks = this.turned
      this.turned = 0
      this.turning = undefined
      if (ticks) void send(DIALS[this.name]?.rotate(ticks), ev.action)
    }, TURN_MS)
  }
  override onDialDown(ev: DialDownEvent<KeySettings>) {
    return send(DIALS[this.name]?.push, ev.action)
  }
  override onTouchTap(ev: TouchTapEvent<KeySettings>) {
    return send(DIALS[this.name]?.push, ev.action)
  }
}
for (const name of [...Object.keys(KEYS), ...Object.keys(DIALS)]) streamDeck.actions.registerAction(new GameAction(name))

// Einstellungen neben der Taste. Den Schlüssel bekommt diese Seite nie zu sehen.
type Wish = { type: 'state' | 'options' | 'leave' } | { type: 'pair'; address: string; code: string }
const tellInspector = () =>
  streamDeck.ui.sendToPropertyInspector({ type: 'state', link: game.link.kind, text: game.link.kind === 'offline' ? game.link.text : '', player: game.player ?? '', address: game.address })
/** Namen erlaubt das Spiel nur mit gewöhnlichen Zeichen. */
const deviceName = () => hostname().replace(/\.local$/i, '').replace(/[^\p{L}\p{N} ._+()'-]/gu, ' ').trim().slice(0, 60) || 'Stream Deck'

async function adopt(account: Account) {
  await streamDeck.settings.setGlobalSettings(account)
  game.use(account)
}
streamDeck.ui.onSendToPlugin<Wish>(async ({ payload }) => {
  try {
    if (payload.type === 'pair') await adopt(await game.pair(String(payload.address), String(payload.code), deviceName()))
    else if (payload.type === 'leave') {
      await game.leave()
      await adopt({ address: game.address })
    }
    else if (payload.type === 'options') await streamDeck.ui.sendToPropertyInspector({ ...(await game.options()), type: 'options' } as never)
    else await tellInspector()
  } catch (error) {
    await streamDeck.ui.sendToPropertyInspector({ type: 'error', about: payload.type, text: error instanceof GameError ? error.message : 'Das hat nicht geklappt.' })
  }
})
streamDeck.system.onSystemDidWakeUp(() => game.wake())

await streamDeck.connect()
game.use(await streamDeck.settings.getGlobalSettings<Account>())
