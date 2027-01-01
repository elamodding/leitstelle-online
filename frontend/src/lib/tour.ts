import type { LessonKey } from './guide'
import type { PictureName } from './pictures'
import type { Org } from './types'

/** Fenster, das ein Kapitel des Rundgangs öffnen kann. */
export type TourAction = 'aao' | 'station' | 'alliance' | 'statistics' | 'settings' | 'start'

export interface TourChapter {
  key: string
  title: string
  text: string
  points: string[]
  picture: PictureName
  /** Diese Lektion zeigt alles direkt im Spiel. */
  lesson?: LessonKey
  action?: { label: string; open: TourAction }
}

const NEXT: Partial<Record<Org, TourChapter['points']>> = {
  fire: ['Baue eine Ausbaustufe für den nächsten Stellplatz. Danach passen eine Drehleiter (DLK) und ein Einsatzleitwagen (ELW). Der ELW braucht einen Zugführer, den bildest du an einer Feuerwehrschule aus.', 'Schicke Leute auf den Lehrgang für Atemschutz (AGT), sobald du neues Personal hast.', 'Eine Rettungswache in der Nähe hilft bei Einsätzen mit Verletzten.'],
  ems: ['Baue eine Ausbaustufe und kaufe einen zweiten Rettungswagen, dann schaffst du mehrere Einsätze zugleich.', 'Ein Notarztstandort mit NEF bringt schwerere und besser bezahlte Fälle.', 'Ein eigenes Krankenhaus kannst du mit Fachabteilungen ausbauen.'],
  police: ['Baue eine Ausbaustufe und kaufe einen zweiten Streifenwagen, viele Einsätze brauchen zwei.', 'Baue den Zellentrakt, wenn deine Zellen oft voll sind.', 'Mit Lehrgängen kommen Diensthunde und Führungsfahrzeuge dazu.'],
  bundeswehr: ['Baue an der Kaserne einen Zug aus, etwa Pioniere, Sanität oder Transport. Jeder bringt eigene Fahrzeuge und Einsätze.', 'Bei zivilen Einsätzen läuft erst ein Antrag auf Amtshilfe. Ein Verbindungskommando verkürzt die Wartezeit.', 'Ein SAR-Kommando bringt Such- und Rettungshubschrauber.'],
  'federal-police': ['Baue eine Ausbaustufe und kaufe einen zweiten Streifenwagen, viele Einsätze brauchen zwei.', 'Mit eigenen Leuten an der Bahn kannst du Strecken schneller sperren.', 'Unter „Planung“, „Streifen und Übungen“ richtest du Kontrollstellen ein.'],
  customs: ['Kaufe einen zweiten Streifenwagen und bilde Hundeführer aus.', 'Unter „Planung“, „Streifen und Übungen“ richtest du Kontrollstellen ein. Findet der Zoll etwas, gibt es eine Prämie.', 'Ein Polizeirevier in der Nähe bringt mehr Abwechslung.'],
  eod: ['Kaufe Transport- und Bergungsfahrzeug, damit größere Funde kommen.', 'Bilde an der Kampfmittelschule Entschärfer aus.', 'Feuerwehr und Polizei helfen beim Absperren und Räumen.'],
  towing: ['Kaufe einen Plateauwagen, er nimmt zwei Fahrzeuge zugleich mit.', 'Mit Lkw-Abschleppwagen und Kran kommen besser bezahlte Aufträge.', 'Eine Feuerwache in der Nähe bringt mehr Unfälle.'],
  water: ['Baue eine Ausbaustufe für den nächsten Stellplatz und hole Taucher oder Strömungsretter dazu.', 'An der Wasserrettungsschule bildest du Taucher und Strömungsretter aus.', 'Eine Rettungswache in der Nähe hilft bei Einsätzen mit Verletzten.'],
  mountain: ['Baue eine Ausbaustufe und kaufe das Quad (ATV), damit kommst du auch in schweres Gelände.', 'Mit dem Lehrgang für Seil und Winde kommt der Gerätewagen Bergrettung dazu.', 'Eine Rettungswache in der Nähe hilft bei Einsätzen mit Verletzten.'],
  sea: ['Baue eine Ausbaustufe und kaufe ein Zugfahrzeug, dann passt auch das schwere Seenotrettungsboot.', 'An der Seenotrettungsschule bildest du Bootsführer und Einsatzleiter aus.', 'Eine Rettungswache in der Nähe hilft bei Einsätzen mit Verletzten.'],
  thw: ['Baue Ausbaustufen für neue Stellplätze. GKW und MzGW zusammen öffnen viele weitere Einsätze.', 'Mit Zugtrupp und Notversorgung schaltest du weitere Fachgruppen frei.', 'Eine Feuerwache in der Nähe bringt mehr Abwechslung.'],
}

/** Rundgang durch das Spiel. `org` ist die Organisation der ersten Wache. */
export function tourChapters(org?: Org): TourChapter[] {
  return [
    {
      key: 'next', title: 'So geht es weiter', text: 'Mehr Fahrzeuge bringen größere und abwechslungsreichere Einsätze. Es kommt nur, was dein Fuhrpark schaffen kann.',
      points: NEXT[org ?? 'fire'] ?? NEXT.fire!, picture: 'expand', lesson: 'expand',
      action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'map', title: 'Karte und Einsatzliste', text: 'Auf der Karte siehst du Wachen, Einsätze und Fahrzeuge, die unterwegs sind.',
      points: ['Klicke ein fahrendes Fahrzeug an und wähle „Verfolgen“, um mitzufahren.', 'Unter „Ebenen“ im Menü blendest du Wachen, Fahrzeuge, Grenzen und mehr ein und aus.', 'Rot: niemand alarmiert. Orange: Es fehlt noch etwas. Gelb: alles unterwegs. Grün: alles vor Ort.', 'In der Einsatzliste filterst du nach Status und stellst das Tempo ein, auch auf Pause.'],
      picture: 'map', lesson: 'screen',
    },
    {
      key: 'dispatch', title: 'Schneller alarmieren', text: 'In der Alarm- und Ausrückeordnung (AAO) speicherst du, welche Fahrzeuge zu einem Stichwort gehören.',
      points: ['Im Einsatzfenster wählen die Tasten 1 bis 9 deine Vorlagen aus, Enter alarmiert.', 'Unter „Weiteralarmieren“ merkst du beschäftigte Fahrzeuge für den nächsten Einsatz vor.', '„Passende auswählen“ oder die Taste 0 hakt die nächsten Fahrzeuge an, die noch gebraucht werden. Sind zu wenige frei, kommen beschäftigte nach ihrem Einsatz dazu.'],
      picture: 'aao', lesson: 'aao', action: { label: 'AAO öffnen', open: 'aao' },
    },
    {
      key: 'calls', title: 'Notrufe annehmen', text: 'Wenn es klingelt, hebst du ab, fragst den Anrufer aus und vergibst das Stichwort.',
      points: ['Frage nach Ort, Lage und Verletzten, das füllt das Einsatzprotokoll.', 'Wie es wirklich aussieht, zeigt sich erst vor Ort. Alarmiere bei Bedarf nach.', 'In den Einstellungen legst du fest, ob alle, einige oder keine Notrufe klingeln.'],
      picture: 'calls',
      action: { label: 'Einstellungen öffnen', open: 'settings' },
    },
    {
      key: 'radio', title: 'Funk und Status', text: 'Jedes Fahrzeug zeigt mit einer Zahl, was es gerade macht.',
      points: ['2 steht einsatzbereit am Standort, 3 ist auf Anfahrt, 4 am Einsatzort, 1 frei auf dem Rückweg.', '5 heißt Sprechwunsch: Klicke die Meldung im Funk an und antworte.', '6 heißt nicht einsatzbereit, meist fehlen Leute oder eine Ausbildung.'],
      picture: 'status',
    },
    {
      key: 'persons', title: 'Patienten und Gefangene', text: 'Der Rettungsdienst sichtet alle Verletzten: Rot ist schwer, Gelb dringend, Grün leicht. In der Patientenakte entscheidest du mit.',
      points: ['Drücke beim Einsatz auf „Behandeln“. Lies den Befund, wähle zwei Maßnahmen und ob es schnell in die Klinik geht. Gute Entscheidungen bringen mehr Credits.', 'Melde das Krankenhaus schon während der Versorgung an, dann fährt der Rettungswagen ohne Sprechwunsch los. Achte auf die passende Fachabteilung.', 'Wer zu lange wartet, dem geht es schlechter. Schicke genug Rettungswagen, bei schweren Fällen auch einen Notarzt.', 'Festgenommene kommen in Zellen deiner Polizeireviere.'],
      picture: 'persons',
    },
    {
      key: 'station', title: 'Wache ausbauen', text: 'In den Details deiner Wache steckt fast alles, was sie besser macht.',
      points: ['Jede Ausbaustufe bringt einen Stellplatz.', 'Erweiterungen schalten neue Fahrzeuge und eigene Einsätze frei.', 'Bauzeiten kannst du mit Credits abkürzen, je Gebäude laufen zwei Arbeiten zugleich.', 'Falsch platziert? Unter „Gebäude verschieben“ suchst du eine neue Stelle, am ersten Tag kostenlos.'],
      picture: 'expand', lesson: 'expand', action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'credits', title: 'Credits verdienen', text: 'Credits sind das Geld im Spiel. Fast alles, was du tust, dreht sich darum.',
      points: ['Jeder fertige Einsatz bringt Credits. Größere Einsätze bringen mehr, brauchen aber mehr Fahrzeuge.', 'Transporte ins passende Krankenhaus und richtig abgefragte Notrufe geben etwas dazu.', 'Oben neben „Credits“ siehst du dein Guthaben. Ein Druck darauf zeigt jede Buchung.', 'Spare zuerst für eine Ausbaustufe, dann für das zweite Fahrzeug.'],
      picture: 'credits',
    },
    {
      key: 'buy', title: 'Fahrzeuge kaufen', text: 'Jedes Fahrzeug kann etwas anderes. Je bunter dein Fuhrpark, desto mehr verschiedene Einsätze kommen.',
      points: ['Öffne die Details deiner Wache und drücke auf „Fahrzeug kaufen“.', 'Du brauchst genug Credits und einen freien Stellplatz. Fehlt der Platz, baue zuerst eine Ausbaustufe.', 'Achte im Datenblatt auf Besatzung und Ausbildung, sonst bleibt das Fahrzeug auf Status 6 stehen.', 'Manche Fahrzeuge schaltet erst eine Erweiterung frei. Welche, steht auf der Karte des Fahrzeugs.'],
      picture: 'shop', lesson: 'buy',
    },
    {
      key: 'equipment', title: 'Anhänger und Container', text: 'Ausrüstung gehört fest zu einem Fahrzeug und rückt immer mit ihm aus.',
      points: ['Anhänger hängen am Zugfahrzeug, Abrollbehälter liegen auf dem Wechsellader.', 'Rollcontainer passen auf Fahrzeuge mit Ladefläche, zum Beispiel GW-L oder MZF.', 'Umladen kannst du in den Details der Wache unter „Ausrüstung“.'],
      picture: 'equipment', action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'staff', title: 'Personal gewinnen', text: 'Ohne Besatzung fährt nichts. Neue Leute gewinnst du in den Details der Wache unter „Personal“.',
      points: ['Hauptamtliche Wachen bezahlen Werbung: Je stärker und länger, desto mehr Leute kommen.', 'Ehrenamtliche Wachen beschreiben eine Aktion, zum Beispiel einen Tag der offenen Tür. Gute Ideen bringen mehr Mitglieder.', 'Sind alle Plätze besetzt, schafft eine Ausbaustufe neue.', 'Ehrenamtliche fahren nach dem Alarm erst zur Wache. Hauptamtliche sind schneller draußen, bekommen aber regelmäßig Gehalt, auch wenn du nicht spielst.'],
      picture: 'staff', lesson: 'staff',
    },
    {
      key: 'training', title: 'Lehrgänge', text: 'Spezialfahrzeuge und viele Einsätze verlangen Fachkräfte. Die bildest du in einer Schule aus.',
      points: ['Jede Organisation hat ihre eigene Schule, sie steht im Baufenster.', 'In den Details der Schule wählst du unter „Lehrgänge“ den Kurs und die Leute aus.', 'Während des Lehrgangs fehlen sie auf der Wache. Schicke also nicht alle zugleich.', 'Im Verbund darfst du auch die gemeinsamen Schulen nutzen.'],
      picture: 'training', lesson: 'training',
    },
    {
      key: 'more', title: 'Weitere Organisationen', text: 'Du bist nicht festgelegt. Jede Organisation darf jederzeit dazukommen.',
      points: ['Feuerwehr, Landespolizei, THW und Rettungsdienst kannst du von Anfang an bauen.', 'Wasser-, Berg- und Seenotrettung kommen später dazu und brauchen das passende Gelände.', 'Auch Hubschrauber gibt es, sie fliegen auf direktem Weg.'],
      picture: 'grow', lesson: 'grow', action: { label: 'Organisation wählen', open: 'start' },
    },
    {
      key: 'alliance', title: 'Gemeinsam im Verbund', text: 'Im Verbund hilfst du anderen und bekommst Hilfe bei großen Einsätzen.',
      points: ['Gib einen Einsatz frei, dann können Mitglieder Fahrzeuge schicken.', 'Großlagen schafft ihr nur zusammen.', 'Aus der Verbundskasse baut ihr gemeinsame Krankenhäuser und Schulen.'],
      picture: 'alliance', lesson: 'alliance', action: { label: 'Verbund öffnen', open: 'alliance' },
    },
    {
      key: 'statistics', title: 'Statistik und Abdeckung', text: 'Hier siehst du, wie gut deine Leitstelle arbeitet.',
      points: ['Die Hilfsfrist zeigt, wie schnell deine Fahrzeuge ankommen.', 'Die Abdeckung auf der Karte zeigt, wo dir noch eine Wache fehlt.', 'In der Rangliste vergleichst du dich mit anderen.'],
      picture: 'statistics', action: { label: 'Statistik öffnen', open: 'statistics' },
    },
  ]
}
