import type { PictureName } from './pictures'
import type { TutorialStep } from './tutorial'

/** Ein Hinweis zeigt mit Rahmen, Pfeil und Sprechblase auf ein Element mit passendem `data-guide`. */
export interface Hint {
  target: string
  title: string
  text: string
  picture?: PictureName
  /** Nur zum Lesen: Der Rest wird abgedunkelt, weiter geht es mit dem Knopf in der Sprechblase. */
  info?: boolean
  /** Nur Rahmen, zum Beispiel um die Karte, auf die man tippen soll. */
  ringOnly?: boolean
}

export type LessonKey = 'screen' | 'expand' | 'staff' | 'buy' | 'training' | 'aao' | 'grow' | 'alliance'

export interface Lesson {
  key: LessonKey
  title: string
  summary: string
  picture: PictureName
  /** Je Schritt zuerst das Ziel, dahinter der Weg dorthin. Gezeigt wird das erste, das gerade zu sehen ist. */
  steps: Hint[][]
}

export const hintKey = (hint: Hint) => `${hint.target}|${hint.title}`

const info = (target: string, title: string, text: string, picture?: PictureName): Hint => ({ target, title, text, picture, info: true })
const act = (target: string, title: string, text: string): Hint => ({ target, title, text })

const panel = (key: string, name: string) => act(`panel-${key}`, `Öffne „${name}“`, `Drücke auf „${name}“, dann geht es dort weiter.`)
const STATION: Hint[] = [
  act('station-details', 'Öffne deine Wache', 'Drücke bei deiner Wache auf „Details“. Dort kaufst du Fahrzeuge, baust aus und gewinnst Personal.'),
  panel('stations', 'Wachen'),
]
const tab = (key: string, name: string): Hint[] => [act(`tab-${key}`, `Wechsle zu „${name}“`, `Oben in der Wache gibt es mehrere Bereiche. Drücke auf „${name}“.`), ...STATION]
const MENU = act('menu-toggle', 'Öffne das Menü', 'Auf kleinen Bildschirmen stecken diese Knöpfe hinter „Menü“.')

/** Steht am Ende jeder Liste, wenn ein Fenster den Weg versperrt. */
export const CLOSE_HINT = act('close', 'Schließe dieses Fenster', 'Danach geht es an der richtigen Stelle weiter.')

export const LESSONS: Lesson[] = [
  {
    key: 'screen', title: 'Dein Bildschirm', summary: 'Karte, Einsätze, Wachen, Funk und Guthaben: Was du wo findest.', picture: 'map',
    steps: [
      [info('map', 'Die Karte', 'Hier siehst du deine Wachen, die Einsätze und alle Fahrzeuge, die unterwegs sind. Sie fahren auf echten Straßen. Mit dem Mausrad oder zwei Fingern zoomst du.', 'map'), panel('map', 'Karte')],
      [info('missions', 'Die Einsatzliste', 'Jeder Einsatz bekommt hier eine Karte. Rot heißt: Es ist noch niemand alarmiert. Gelb heißt: Fahrzeuge sind unterwegs. Grün heißt: Es wird gearbeitet.', 'mission'), panel('missions', 'Einsätze')],
      [info('speed', 'Das Tempo', 'Hier stellst du ein, wie schnell neue Einsätze kommen. Bei „Pause“ kommt keiner dazu, laufende gehen weiter.'), panel('missions', 'Einsätze')],
      [info('stations', 'Deine Wachen', 'Hier stehen deine Wachen mit ihren Fahrzeugen. Die Zahl vor jedem Fahrzeug ist sein Status, sie sagt dir, was es gerade macht.', 'status'), panel('stations', 'Wachen')],
      [info('radio', 'Der Funk', 'Deine Fahrzeuge melden hier jeden Schritt. Wird eine Meldung rot, möchte jemand mit dir sprechen. Dann drückst du darauf und antwortest.'), panel('radio', 'Funk')],
      [info('credits', 'Dein Guthaben', 'Credits sind das Geld im Spiel. Du bekommst sie für fertige Einsätze und bezahlst damit Fahrzeuge, Ausbauten und Personal. Ein Druck darauf zeigt dir jede Buchung.', 'credits')],
      [info('help', 'Hilfe findest du immer hier', 'Unter „Hilfe“ stehen Antworten auf häufige Fragen. Alle Lektionen kannst du dort jederzeit wiederholen.'), MENU],
    ],
  },
  {
    key: 'expand', title: 'Wache ausbauen', summary: 'Neue Stellplätze, mehr Leute und Erweiterungen.', picture: 'expand',
    steps: [
      [info('expansion-level', 'Ausbaustufen', 'Jedes Fahrzeug braucht einen Stellplatz, und deine Wache beginnt mit einem einzigen. Jede Ausbaustufe bringt einen weiteren und dazu Plätze für mehr Personal. Auf dem Knopf steht der Preis, daneben die Bauzeit.', 'expand'), ...tab('expansion', 'Ausbau')],
      [info('expansion-list', 'Erweiterungen', 'Erweiterungen machen aus deiner Wache etwas Besonderes: Sie schalten Fahrzeuge frei, bringen eigene Stellplätze oder neue Arten von Einsätzen. Fehlt etwas dafür, steht der Grund in Gelb darunter.'), ...tab('expansion', 'Ausbau')],
      [info('expansion-funds', 'So gehst du am besten vor', 'Baue zuerst die nächste Stufe, sobald das Geld reicht. Während der Bauzeit arbeitet deine Wache normal weiter. Wer nicht warten will, zahlt Credits und ist sofort fertig. Zwei Arbeiten laufen je Gebäude zugleich.'), ...tab('expansion', 'Ausbau')],
    ],
  },
  {
    key: 'staff', title: 'Personal gewinnen', summary: 'Woher neue Leute kommen und wer mitfährt.', picture: 'staff',
    steps: [
      [info('campaign', 'Neue Leute gewinnen', 'Ohne Leute fährt kein Fahrzeug. Hauptamtliche Wachen bezahlen hier Werbung: Stärke und Dauer wählen, fertig. Ehrenamtliche Wachen beschreiben eine Aktion, zum Beispiel einen Tag der offenen Tür. Je besser die Idee, desto mehr machen mit.', 'staff'), ...tab('staff', 'Personal')],
      [info('staff-list', 'Deine Mannschaft', 'Hier steht jede Person mit ihren Ausbildungen und ihrem Fahrzeug. Neue kommen nach und nach dazu, solange die Aktion läuft und Plätze frei sind. Sind alle Plätze belegt, hilft eine Ausbaustufe.'), ...tab('staff', 'Personal')],
      [info('vehicle-list', 'Wer sitzt im Fahrzeug?', 'Die Besatzung steht hinter jedem Fahrzeug. Zeigt es Status 6, fehlen Leute oder eine Ausbildung, der Grund steht darunter. Hauptamtliche Wachen füllen mit „Besetzen“ auf, Ehrenamtliche kommen bei jedem Alarm von selbst.', 'status'), ...tab('vehicles', 'Fahrzeuge')],
    ],
  },
  {
    key: 'buy', title: 'Fahrzeug kaufen', summary: 'Welches Fahrzeug was kann und was es braucht.', picture: 'shop',
    steps: [
      [info('shop-cards', 'Das Angebot', 'Hier stehen alle Fahrzeuge, die auf diese Wache passen. Drücke auf eine Karte, um sie dir genauer anzusehen. Blasse Fahrzeuge sind noch zu teuer oder brauchen erst eine Erweiterung.'),
        act('shop-open', 'Öffne den Fahrzeugkauf', 'Drücke auf „Fahrzeug kaufen“. Umsehen kostet nichts.'), ...tab('vehicles', 'Fahrzeuge')],
      [info('shop-detail', 'Das Datenblatt', 'Hier liest du, was ein Fahrzeug kann: Besatzung, Wasser, Pumpe und welche Ausbildung es verlangt. Achte auf die Besatzung. Ein Fahrzeug mit neun Plätzen braucht auch neun Leute auf der Wache.', 'vehicle'),
        act('shop-open', 'Öffne den Fahrzeugkauf', 'Drücke auf „Fahrzeug kaufen“.'), ...tab('vehicles', 'Fahrzeuge')],
      [info('shop-buy', 'Kaufen', 'Mit diesem Knopf gehört es dir und steht sofort auf der Wache. Du brauchst Credits und einen freien Stellplatz. Geht es gerade nicht, steht der Grund darunter. Je mehr Fahrzeuge auf einer Wache stehen, desto mehr Einsätze kommen dort zugleich.', 'shop'),
        act('shop-open', 'Öffne den Fahrzeugkauf', 'Drücke auf „Fahrzeug kaufen“.'), ...tab('vehicles', 'Fahrzeuge')],
    ],
  },
  {
    key: 'training', title: 'Lehrgänge', summary: 'Fachkräfte für besondere Fahrzeuge ausbilden.', picture: 'training',
    steps: [
      [info('staff-list', 'Wer kann was?', 'In der Spalte „Ausbildungen“ siehst du, was deine Leute gelernt haben. Manche Fahrzeuge und Einsätze verlangen Fachkräfte, zum Beispiel für Atemschutz bei Bränden.', 'training'), ...tab('staff', 'Personal')],
      [info('build-menu', 'Eine Schule bauen', 'Lehrgänge finden in einer Schule statt. Sie steht im Baumenü bei ihrer Organisation und kostet mehr als eine Wache, das ist also ein Ziel für später. Bist du in einem Verbund, darfst du auch seine Schulen nutzen.'), panel('stations', 'Wachen')],
      [info('stations', 'Einen Lehrgang starten', 'Steht die Schule, öffnest du ihre „Details“ und dort „Lehrgänge“. Du wählst den Lehrgang und die Leute aus. Sie fehlen so lange auf der Wache und kommen mit der neuen Ausbildung zurück.'), panel('stations', 'Wachen')],
    ],
  },
  {
    key: 'aao', title: 'Schneller alarmieren', summary: 'Mit eigenen Vorlagen auf einen Tastendruck.', picture: 'aao',
    steps: [
      [info('aao-list', 'Deine Alarmvorlagen', 'AAO heißt Alarm- und Ausrückeordnung. Eine Vorlage merkt sich, welche Fahrzeuge zusammen losfahren. Im Einsatzfenster genügt dann ein Druck auf die Vorlage oder ihre Taste, und die nächsten freien Fahrzeuge sind ausgewählt.', 'aao'),
        act('aao-open', 'Öffne die AAO', 'Drücke auf „AAO“, dort liegen deine Alarmvorlagen.'), MENU],
      [info('aao-new', 'Eigene Vorlage anlegen', 'Gib ihr einen Namen, eine Taste und die Fahrzeuge. Ein guter Anfang: ein Löschfahrzeug auf Taste 1, ein Rettungswagen auf Taste 2.'),
        act('aao-open', 'Öffne die AAO', 'Drücke auf „AAO“, dort liegen deine Alarmvorlagen.'), MENU],
    ],
  },
  {
    key: 'grow', title: 'Zweite Wache bauen', summary: 'Wann sich der nächste Standort lohnt und wo er hingehört.', picture: 'grow',
    steps: [
      [info('build-menu', 'Neue Gebäude', 'Hier baust du weitere Wachen, auch von anderen Organisationen. Eine Rettungswache neben der Feuerwehr hilft zum Beispiel bei Einsätzen mit Verletzten. Jede Wache bringt dir mehr Einsätze zur gleichen Zeit.', 'grow'), panel('stations', 'Wachen')],
      [info('layers', 'Der richtige Platz', 'Unter „Ebenen“ schaltest du die Abdeckung ein. Sie färbt, was deine Fahrzeuge schnell erreichen. Wo noch nichts gefärbt ist, lohnt sich der nächste Standort. Einsätze entstehen im Umkreis der Wache.', 'station'), panel('map', 'Karte')],
    ],
  },
  {
    key: 'alliance', title: 'Gemeinsam im Verbund', summary: 'Mit anderen helfen und Großlagen schaffen.', picture: 'alliance',
    steps: [
      [info('alliance-open', 'Einem Verbund beitreten', 'Hier findest du Verbünde oder gründest einen eigenen. Im Verbund gibst du Einsätze frei, dann schicken andere Fahrzeuge dazu. Große Lagen schafft ihr nur zusammen, und Schulen und Krankenhäuser des Verbunds darfst du mitbenutzen.', 'alliance'), MENU],
    ],
  },
]

/** Die Lektionen nach dem ersten Einsatz, in dieser Reihenfolge angeboten. */
export const NEXT_LESSONS = LESSONS.filter((l) => l.key !== 'screen')

/** Weg durch die Einführung bis zum ersten Einsatz. Gelesene Hinweise fallen weg, dann kommt der nächste dran. */
export function basicHints(step: TutorialStep, placing: boolean): Hint[] {
  switch (step) {
    case 'station':
      return placing ? [
        info('build-cost', 'Das bekommst du', 'Hier steht, was deine Wache kostet und was dazugehört. Die ersten Leute sind gleich dabei, ein Stellplatz für ein Fahrzeug auch.', 'station'),
        info('build-staffing', 'Ehrenamt oder Hauptamt?', 'Ehrenamtliche kosten nichts, fahren nach dem Alarm aber erst zur Wache. Hauptamtliche sind schneller draußen und bekommen Gehalt. Später kannst du wechseln.'),
        info('build-vehicle', 'Dein erstes Fahrzeug', 'Du kaufst es gleich mit. Der Vorschlag passt gut für den Anfang, du kannst ihn einfach übernehmen.', 'vehicle'),
        act('build-submit', 'Jetzt bauen', 'Alles gewählt? Dann drücke hier. Das Geld reicht für den Anfang, danach verdienst du mit Einsätzen neues.'),
        act('place-here', 'Hier bauen', 'Der Kreis zeigt, wo die meisten Einsätze entstehen. Gefällt dir die Stelle, drücke auf „Hier bauen“.'),
        info('place-search', 'Such deinen Ort', 'Gib hier deinen Wohnort oder eine Adresse ein und wähle einen Vorschlag, dann springt die Karte dorthin. Danach zeigst du auf der Karte die Stelle für deine Wache.', 'station'),
        { ...act('map', 'Tippe auf die Karte', 'Tippe dorthin, wo deine Wache stehen soll.'), ringOnly: true },
        panel('map', 'Karte'),
      ] : [
        act('start-first', 'Womit fängst du an?', 'Drücke auf eine der Karten. Die Feuerwehr ist ein guter Anfang. Alle anderen baust du später dazu.'),
        act('bar-start', 'Hier geht es los', 'Drücke auf den leuchtenden Knopf und such dir deine erste Organisation aus.'),
      ]
    case 'build':
      return [act('skip-work', 'Sofort fertig bauen', 'Bauen dauert sonst seine Zeit. Dein erstes Gebäude darfst du kostenlos sofort fertigstellen, drücke hier.'), ...STATION]
    case 'vehicle':
      return [
        info('shop-cards', 'Such dir ein Fahrzeug aus', 'Drücke auf eine Karte, um ein Fahrzeug genauer anzusehen. Blasse sind noch zu teuer oder brauchen eine Erweiterung.', 'vehicle'),
        act('shop-buy', 'Kaufe dein Fahrzeug', 'Darüber steht, wie viele Leute mitfahren und was es kann. Mit diesem Knopf gehört es dir.'),
        act('shop-open', 'Fahrzeug kaufen', 'Ohne Fahrzeug kommen keine Einsätze. Drücke hier, um dein erstes auszusuchen.'),
        ...tab('vehicles', 'Fahrzeuge'),
      ]
    case 'alarm':
      return [
        info('mission-needs', 'Das wird gebraucht', 'Hier steht, was an der Einsatzstelle noch fehlt. Die Liste wird kürzer, sobald Fahrzeuge ankommen.', 'mission'),
        act('alarm-send', 'Schick sie los!', 'Dein Fahrzeug ist ausgewählt. Drücke auf „Alarmieren“.'),
        act('mission-vehicle', 'Hake dein Fahrzeug an', 'Hier stehen deine freien Fahrzeuge, das nächste zuerst. Setze den Haken bei deinem Fahrzeug.'),
        act('mission-free', 'Gerade ist kein Fahrzeug frei', 'Warte, bis eines zurück ist. Zeigt es Status 6, fehlen Leute oder eine Ausbildung. Der Grund steht in deiner Wache beim Fahrzeug.'),
        act('mission-open', 'Dein erster Einsatz!', 'Jemand braucht Hilfe. Drücke auf „Alarm“, um den Einsatz zu öffnen.'),
        panel('missions', 'Einsätze'),
      ]
    case 'work':
      return [
        info('mission-enroute', 'Sie sind unterwegs', 'Status 3 heißt: auf Anfahrt. Dahinter steht, wann dein Fahrzeug ankommt. Du kannst jederzeit weitere nachalarmieren.', 'status'),
        info('map', 'Schau ihnen zu', 'Dein Fahrzeug fährt auf echten Straßen zum Einsatz. Drücke es auf der Karte an und wähle „Verfolgen“, dann fährt die Karte mit.', 'map'),
        panel('map', 'Karte'),
      ]
    case 'scene':
      return [info('mission-progress', 'Jetzt wird gearbeitet', 'Der Balken zeigt, wie weit der Einsatz ist, darunter steht die Restzeit. Ist er voll, bekommst du deine Credits, und das Fahrzeug fährt zurück.', 'credits')]
    case 'transport':
      return [
        act('transport-go', 'Wähle ein Ziel', 'Oben stehen die nächsten Ziele mit Fahrzeit. Nimm eines mit freiem Platz und passender Abteilung und drücke auf „Anfahren“.'),
        act('radio-request', 'Dein Fahrzeug möchte sprechen', 'Status 5 ist ein Sprechwunsch. Drücke auf die rote Meldung, dann hörst du, was los ist.'),
        panel('radio', 'Funk'),
      ]
    default:
      return []
  }
}

export interface Box { x: number; y: number; width: number; height: number }
export type Side = 'below' | 'above' | 'right' | 'left' | 'inside'

const MARGIN = 10

/** Platz für die Sprechblase: neben dem Ziel, sodass es frei bleibt. `gap` lässt Raum für den Pfeil. */
export function placeBubble(target: Box, bubble: { width: number; height: number }, view: { width: number; height: number }, gap = 46): { x: number; y: number; side: Side } {
  const clamp = (value: number, size: number, limit: number) => Math.max(MARGIN, Math.min(value, limit - size - MARGIN))
  const x = clamp(target.x + target.width / 2 - bubble.width / 2, bubble.width, view.width)
  const y = clamp(target.y + target.height / 2 - bubble.height / 2, bubble.height, view.height)
  const below = target.y + target.height + gap
  if (below + bubble.height + MARGIN <= view.height) return { x, y: below, side: 'below' }
  if (target.y - gap - bubble.height >= MARGIN) return { x, y: target.y - gap - bubble.height, side: 'above' }
  const left = target.x - gap - bubble.width
  if (left >= MARGIN) return { x: left, y, side: 'left' }
  const right = target.x + target.width + gap
  if (right + bubble.width + MARGIN <= view.width) return { x: right, y, side: 'right' }
  // Zu groß für ein Daneben: unten hinein, bei kleinen Zielen an den Rand gegenüber.
  const top = target.y + target.height / 2 > view.height / 2 && target.height < view.height / 2
  return { x, y: top ? MARGIN : view.height - bubble.height - MARGIN, side: 'inside' }
}
