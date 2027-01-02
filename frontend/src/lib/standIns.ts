import L from 'leaflet'

/**
 * Auf der Zeichenfläche sind Fahrzeuge und Wachen nur Bilder. Was man anfasst, wird deshalb für diese Zeit zum echten Zeichen von
 * Leaflet, mit Namen, Menü und allem, was daran hängt.
 */
export interface StandIn extends L.Marker {
  /** Steht gerade als echtes Zeichen auf der Karte. */
  held?: boolean
  /** Außer seinem Hinweis gibt es nichts zu öffnen. Angetippt bleibt er so lange stehen, dass man ihn lesen kann. */
  hint?: boolean
}

export interface StandInOptions {
  /**
   * Was liegt hier auf der Zeichenfläche?
   *
   * @param reach so viele Bildpunkte daneben zählen noch
   * @param top   nur, was auch über den echten Zeichen der Karte liegt
   */
  hit: (point: L.Point, reach: number, top: boolean) => StandIn | undefined
  /** `held` hat sich geändert. Das echte Zeichen muss danach sofort auf der Karte stehen. */
  changed: (marker: StandIn) => void
  /** Mitten im Zoomen ist nur für einen Augenblick etwas anderes unter der Maus. */
  still: () => boolean
  /** Ohne Mauszeiger gibt es kein Darüberfahren. */
  touch: boolean
}

/** Mit dem Finger trifft man nicht so genau. */
const FINGER = 9
/** Diese Ebene liegt unter den Wachen, was darauf ist, verdeckt sie nicht. */
const BELOW = '.leaflet-real-signs-pane'
/** Und diese über den Fahrzeugen der Zeichenfläche. */
const ABOVE = '.leaflet-front-pane'
const SIGN = '.leaflet-marker-icon'
const HINT_MS = 4000
const SOLID = `${SIGN}, .leaflet-popup, .leaflet-control`

export function standIns(map: L.Map, { hit, changed, still, touch }: StandInOptions) {
  const box = map.getContainer()
  let over: StandIn | undefined
  let focused: StandIn | undefined
  /** Letzte Bewegung der Maus und ihre Stelle auf der Karte. In jedem Bild danach zu fragen, kostet jedes Mal eine Berechnung der ganzen Seite. */
  let mouse: { event: MouseEvent; at: L.Point } | undefined

  function hold(marker: StandIn) {
    if (marker.held) return
    marker.held = true
    changed(marker)
  }
  /** Solange das Menü offen ist, bleibt es das echte. */
  function release(marker: StandIn | undefined) {
    if (!marker?.held || marker === over || marker === focused || marker.isPopupOpen()) return
    marker.closeTooltip()
    marker.held = false
    changed(marker)
  }
  map.on('popupclose', (e) => {
    const source = (e.popup as unknown as { _source?: StandIn })._source
    // Leaflet schließt auch beim Wegnehmen des Zeichens, dann ist hier nichts mehr zu tun.
    if (source?.held) setTimeout(() => release(source))
  })

  function point(marker: StandIn | undefined) {
    if (marker === over) return
    const before = over
    over = marker
    release(before)
    if (!marker) return
    hold(marker)
    // Der Browser meldet die Maus erst mit ihrer nächsten Bewegung am neuen Zeichen.
    marker.fire('mouseover', { latlng: marker.getLatLng() })
  }
  /** Was von der Zeichenfläche unter der Maus liegt und nicht von etwas Echtem verdeckt ist. */
  function under({ target }: MouseEvent, at: L.Point, reach: number): StandIn | undefined {
    const solid = target instanceof Element ? target.closest(SOLID) : null
    if (!solid || solid.closest(BELOW)) return hit(at, reach, false)
    // Unter einer stehenden Maus kann es schon weitergefahren sein.
    if (over && solid === over.getElement()) return hit(at, 2, false)
    return solid.matches(SIGN) && !solid.closest(ABOVE) ? hit(at, 0, true) : undefined
  }
  const dragging = map.dragging as L.Handler & { moving?: () => boolean; moved?: () => boolean } | undefined
  function look() {
    if (!mouse || !still() || dragging?.moving?.()) return
    point(under(mouse.event, mouse.at, 0))
  }
  const leave = () => {
    mouse = undefined
    point(undefined)
  }
  const move = (e: MouseEvent) => {
    mouse = { event: e, at: map.mouseEventToContainerPoint(e) }
    look()
  }
  /**
   * Klick auf die freie Karte. Das echte Zeichen kann erst beim Antippen entstehen, deshalb kommt der Klick von hier.
   * @param exact ohne Nachsicht für den Finger, etwa beim Setzen einer Wache
   */
  function press(at: L.Point, exact = false): boolean {
    const marker = hit(at, touch && !exact ? FINGER : 0, false)
    if (!marker) return false
    activate(marker)
    return true
  }
  function activate(marker: StandIn) {
    hold(marker)
    marker.fire('click', { latlng: marker.getLatLng() })
    // Ohne Menü hat es seinen Dienst getan.
    setTimeout(() => release(marker), marker.hint ? HINT_MS : 300)
  }
  /** Angetippt ist, was oben liegt, auch wenn der Browser nur das echte Zeichen darunter kennt. */
  function through(e: MouseEvent) {
    if (!(e.target instanceof Element) || !e.target.closest(SIGN) || dragging?.moved?.() || e.target.closest(SIGN) === over?.getElement()) return
    const marker = under(e, map.mouseEventToContainerPoint(e), 0)
    if (!marker || marker.held) return
    e.stopPropagation()
    activate(marker)
  }
  if (!touch) {
    box.addEventListener('mousemove', move)
    box.addEventListener('mouseleave', leave)
  }
  box.addEventListener('click', through, true)

  return {
    press,
    activate,
    /** Fahrzeuge fahren auch unter einer stehenden Maus durch. */
    look,
    /** Mit der Tastatur ausgewählt, sichtbar umrandet. */
    focus(marker: StandIn | undefined) {
      const before = focused
      if (before === marker) return
      focused = marker
      before?.getElement()?.classList.remove('chosen')
      release(before)
      if (!marker) return
      hold(marker)
      marker.getElement()?.classList.add('chosen')
      marker.openTooltip()
    },
    /** Das Zeichen gibt es nicht mehr. */
    forget(marker: StandIn) {
      if (over === marker) over = undefined
      if (focused === marker) focused = undefined
      marker.held = false
    },
    close() {
      box.removeEventListener('mousemove', move)
      box.removeEventListener('mouseleave', leave)
      box.removeEventListener('click', through, true)
    },
  }
}

export interface Listed<T> { key: string; name: string; marker: T }

/**
 * Alles auf der Zeichenfläche noch einmal als Liste von Knöpfen: für die Tabulatortaste und für Vorlesegeräte. Zu sehen ist davon
 * nichts, das ausgewählte Zeichen leuchtet auf der Karte.
 */
export function signList<T extends StandIn>(parent: HTMLElement, { entries, focus, activate }: { entries: () => Listed<T>[]; focus: (marker: T | undefined) => void; activate: (marker: T) => void }) {
  const list = document.createElement('div')
  list.className = 'sign-list'
  list.setAttribute('role', 'group')
  list.setAttribute('aria-label', 'Zeichen auf der Karte')
  parent.append(list)
  const buttons = new Map<string, { button: HTMLButtonElement; marker: T }>()
  const markerOf = (target: EventTarget | null) => (target instanceof HTMLElement ? buttons.get(target.dataset.key ?? '')?.marker : undefined)
  list.addEventListener('focusin', (e) => focus(markerOf(e.target)))
  list.addEventListener('focusout', () => focus(undefined))
  list.addEventListener('click', (e) => {
    e.stopPropagation()
    const marker = markerOf(e.target)
    if (marker) activate(marker)
  })
  let waiting = 0
  let closed = false
  /** Neues kommt in Ruhe dazu, nicht mitten in einer Bewegung der Karte. */
  const idle = (run: () => void) => (typeof requestIdleCallback === 'undefined' ? window.setTimeout(run, 200) : requestIdleCallback(run, { timeout: 2000 }))
  function update() {
    waiting = 0
    if (closed) return
    const now = new Map(entries().map((e) => [e.key, e]))
    for (const [key, { button }] of buttons) {
      if (now.has(key)) continue
      button.remove()
      buttons.delete(key)
    }
    const added = document.createDocumentFragment()
    for (const { key, name, marker } of now.values()) {
      const known = buttons.get(key)
      if (known) {
        known.marker = marker
        if (known.button.textContent !== name) known.button.textContent = name
        continue
      }
      const button = document.createElement('button')
      button.type = 'button'
      button.dataset.key = key
      // Namen kommen von Spielern, deshalb nur als Text.
      button.textContent = name
      buttons.set(key, { button, marker })
      added.append(button)
    }
    list.append(added)
  }
  return {
    update: () => (waiting ||= idle(update)),
    close() {
      closed = true
      list.remove()
    },
  }
}
