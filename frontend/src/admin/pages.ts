import type { Permission } from './types'

export type PageKey =
  | 'dashboard' | 'statistik' | 'live' | 'spieler' | 'raenge' | 'verbuende' | 'massenaktionen' | 'inhalte' | 'texte' | 'wirtschaft'
  | 'events' | 'booster' | 'meilensteine' | 'missionen' | 'auszeichnungen' | 'feiertage' | 'creator' | 'schulen' | 'moderation' | 'kommunikation' | 'tickets' | 'bewerbungen' | 'sicherheit' | 'system' | 'server' | 'audit' | 'team' | 'spenden' | 'rechtliches'

/** Zeichen aus `UiIcon`. */
type IconName = 'target' | 'chart' | 'map' | 'person' | 'people' | 'shield' | 'help' | 'mail' | 'hide' | 'missions' | 'rules' | 'school' | 'coins' | 'up' | 'calendar' | 'bolt' | 'flag' | 'star' | 'gift' | 'share' | 'sliders' | 'wrench' | 'filter' | 'search' | 'windows' | 'bell'

export interface Page {
  key: PageKey
  label: string
  /** Wofür die Seite da ist, in einem Satz. */
  about: string
  icon: IconName
  /** Fehlt bei Seiten, die nur der Owner sieht. */
  permission?: Permission
  /** Wonach man sonst noch suchen würde. */
  words?: string
}

/** Navigation nach Aufgaben geordnet. */
export const GROUPS: { key: string; label: string; pages: Page[] }[] = [
  {
    key: 'ueberblick', label: 'Überblick', pages: [
      { key: 'dashboard', label: 'Übersicht', about: 'Was gerade ansteht, wie es dem Spiel geht und wer online ist.', icon: 'target', permission: 'DASHBOARD', words: 'dashboard startseite systemzustand zu erledigen termine online' },
      { key: 'statistik', label: 'Statistiken', about: 'Alle Zahlen des Spiels nach Themen, mit Vergleich zum Zeitraum davor.', icon: 'chart', permission: 'STATISTICS', words: 'zahlen diagramme auswertung verlauf csv export' },
      { key: 'live', label: 'Live-Leitstand', about: 'Alle laufenden Einsätze auf der Karte. Mit dem passenden Recht erstellst du hier auch eigene Lagen.', icon: 'map', permission: 'LIVE_VIEW', words: 'karte einsätze erstellen großlage global bereitstellungsraum' },
    ],
  },
  {
    key: 'spieler', label: 'Spieler', pages: [
      { key: 'spieler', label: 'Spieler', about: 'Jedes Konto mit Gebäuden, Fahrzeugen, Personal und Verlauf.', icon: 'person', permission: 'PLAYERS_VIEW', words: 'konten accounts sperren credits social media' },
      { key: 'verbuende', label: 'Verbünde', about: 'Mitglieder, Kasse, Ränge und Projekte aller Verbünde.', icon: 'people', permission: 'ALLIANCES', words: 'verband allianz werbung verbandsevent' },
      { key: 'moderation', label: 'Moderation', about: 'Was Spieler melden oder einreichen und was das Team prüfen muss.', icon: 'shield', permission: 'MODERATION', words: 'meldungen melden chat verwarnen' },
      { key: 'tickets', label: 'Tickets', about: 'Fragen und Fehler von Spielern, aus dem Spiel und von Discord.', icon: 'help', permission: 'TICKETS', words: 'support hilfe fragen' },
      { key: 'bewerbungen', label: 'Bewerbungen', about: 'Wer ins Team möchte: Bewerbungen lesen, entscheiden und das Formular einstellen.', icon: 'star', permission: 'APPLICATIONS', words: 'team bewerben bewerbung mitmachen posten formular fragen mindestalter' },
      { key: 'kommunikation', label: 'Kommunikation', about: 'Alles, was du den Spielern mitteilst: im Spiel, per E-Mail und auf den Websites.', icon: 'mail', permission: 'COMMUNICATION', words: 'rundnachricht postfach popup' },
      { key: 'sicherheit', label: 'Sicherheit', about: 'Auffällige Konten, Anmeldungen und gesperrte Adressen.', icon: 'hide', permission: 'SECURITY', words: 'ip sperre mehrfachkonten betrug' },
      { key: 'massenaktionen', label: 'Massenaktionen', about: 'Eine Aktion für viele Spieler auf einmal, vorher mit Vorschau.', icon: 'filter', permission: 'BULK', words: 'alle spieler credits verteilen einsätze beenden' },
    ],
  },
  {
    key: 'inhalte', label: 'Spielinhalte', pages: [
      { key: 'inhalte', label: 'Inhalte', about: 'Einsätze, Fahrzeuge, Ausrüstung, Gebäude und Ausbildungen des Spiels.', icon: 'missions', permission: 'CONTENT', words: 'fahrzeuge gebäude einsätze vorlagen lehrgänge ausrüstung import export' },
      { key: 'texte', label: 'Texte und Symbole', about: 'Rückmeldungen, Funkrufnamen, eigene Symbole und das Video-Fenster.', icon: 'rules', permission: 'CONTENT', words: 'icons namen video film' },
      { key: 'schulen', label: 'Globale Schulen', about: 'Schulen des Teams, an denen alle Spieler Lehrgänge besuchen können.', icon: 'school', permission: 'CONTENT', words: 'lehrgang ausbildung' },
      { key: 'events', label: 'Events', about: 'Zeitlich begrenzte Aktionen mit Zuschlägen, Rabatten und Belohnungen.', icon: 'calendar', permission: 'EVENTS', words: 'aktion rabatt gemeinschaftsziel' },
      { key: 'feiertage', label: 'Feiertage', about: 'Schmuck, besondere Einsätze und Extra-Missionen, die sich jedes Jahr von selbst einschalten.', icon: 'star', permission: 'BOOSTERS', words: 'weihnachten silvester schnee' },
    ],
  },
  {
    key: 'belohnungen', label: 'Wirtschaft und Belohnungen', pages: [
      { key: 'wirtschaft', label: 'Wirtschaft', about: 'Was Spieler verdienen und bezahlen.', icon: 'coins', permission: 'ECONOMY', words: 'preise vergütung gehälter' },
      { key: 'raenge', label: 'Ränge', about: 'Die Laufbahn der Spieler: ab wie vielen Punkten welcher Rang kommt.', icon: 'up', permission: 'ECONOMY', words: 'rangpunkte beförderung' },
      { key: 'booster', label: 'Booster und Belohnungen', about: 'Booster verschenken und sehen, wer welche hat.', icon: 'bolt', permission: 'BOOSTERS', words: 'geschenk tägliche belohnung' },
      { key: 'missionen', label: 'Missionen', about: 'Woraus das Spiel die täglichen, wöchentlichen und monatlichen Aufgaben auslost.', icon: 'flag', permission: 'BOOSTERS', words: 'täglich wöchentlich monatlich quest' },
      { key: 'auszeichnungen', label: 'Auszeichnungen', about: 'Medaillen, die Spieler für ihre Leistungen bekommen.', icon: 'star', permission: 'BOOSTERS', words: 'medaillen orden' },
      { key: 'meilensteine', label: 'Meilensteine', about: 'Belohnungen für alle, wenn das Spiel eine neue Spielerzahl erreicht.', icon: 'gift', permission: 'BOOSTERS', words: 'danke discord' },
      { key: 'creator', label: 'Creator-Codes', about: 'Codes, mit denen Content Creator neue Spieler werben.', icon: 'share', permission: 'CREATORS', words: 'werbung code content' },
    ],
  },
  {
    key: 'betrieb', label: 'Betrieb', pages: [
      { key: 'system', label: 'System', about: 'Regeln des Spiels, Wartung und Sicherungen.', icon: 'sliders', permission: 'SYSTEM', words: 'einstellungen konfiguration' },
      { key: 'server', label: 'Server und KI', about: 'Dienste, Anbindungen und Updates. Nur für den Owner.', icon: 'windows', words: 'neustart tls smtp bot elevenlabs' },
      { key: 'spenden', label: 'Spendenseite', about: 'Die öffentliche Seite für freiwillige Spenden, ohne Gegenleistung im Spiel.', icon: 'coins', words: 'donation geld paypal website unterstützen adresse subdomain' },
      { key: 'rechtliches', label: 'Impressum und Datenschutz', about: 'Wer die Website betreibt und welche Daten sie speichert. Beides steht im Spiel und auf allen Websites.', icon: 'rules', words: 'dsgvo anschrift adresse betreiber rechtliches gdpr datenschutzerklärung legal' },
      { key: 'team', label: 'Team und Rechte', about: 'Wer zum Team gehört und was jeder Rang darf.', icon: 'shield', words: 'rollen admin moderator support' },
      { key: 'audit', label: 'Audit-Log', about: 'Wer wann was geändert hat. Nur der Owner kann das Protokoll leeren.', icon: 'search', permission: 'AUDIT', words: 'protokoll wer hat was geändert leeren löschen' },
    ],
  },
]
export const PAGES: Page[] = GROUPS.flatMap((g) => g.pages)

/** `owner`: nur für den Owner. */
export interface TabDef { key: string; label: string; words?: string; owner?: boolean }
/** Reiter der Seiten. Sie stehen in der Adresse und lassen sich dadurch verlinken und suchen. */
export const TABS = {
  moderation: [
    { key: 'meldungen', label: 'Meldungen' }, { key: 'grafiken', label: 'Grafiken', words: 'grafikpacks' }, { key: 'toene', label: 'Töne', words: 'soundpacks' },
    { key: 'einsaetze', label: 'Einsätze', words: 'eigene einsätze creator' }, { key: 'kliniken', label: 'Klinikgruppen', words: 'krankenhaus klinik umbenennen auflösen' }, { key: 'wortfilter', label: 'Wortfilter', words: 'schimpfwörter' },
  ],
  kommunikation: [
    { key: 'ankuendigungen', label: 'Ankündigungen' }, { key: 'popups', label: 'Pop-ups', words: 'popup fenster nachricht an alle spieler' }, { key: 'neuigkeiten', label: 'Neuigkeiten', words: 'news website artikel bild anheften adresse subdomain feed' }, { key: 'nachrichten', label: 'Nachrichten' }, { key: 'newsletter', label: 'Newsletter' },
    { key: 'forum', label: 'Forum', words: 'bereiche themen discord adresse subdomain website' },
    { key: 'wiki', label: 'Wiki', words: 'anleitungen artikel hinweise nachschlagen adresse subdomain website' },
  ],
  bewerbungen: [{ key: 'eingegangen', label: 'Eingegangen', words: 'annehmen ablehnen offen' }, { key: 'formular', label: 'Formular', words: 'posten fragen mindestalter einschalten' }],
  texte: [{ key: 'bausteine', label: 'Textbausteine' }, { key: 'funkrufnamen', label: 'Funkrufnamen' }, { key: 'symbole', label: 'Symbole' }, { key: 'video', label: 'Video-Fenster', words: 'videos der spieler youtube speicher' }],
  missionen: [{ key: 'taeglich', label: 'Täglich' }, { key: 'woechentlich', label: 'Wöchentlich' }, { key: 'monatlich', label: 'Monatlich' }],
  booster: [
    { key: 'vergeben', label: 'Vergeben' }, { key: 'laufend', label: 'Laufend' }, { key: 'spieler', label: 'Nach Spieler', words: 'bestand' }, { key: 'besondere', label: 'Besondere Belohnungen', words: 'silvester abholen' },
  ],
  sicherheit: [
    { key: 'auffaelligkeiten', label: 'Auffälligkeiten' }, { key: 'adressen', label: 'Adressen' }, { key: 'anmeldungen', label: 'Anmeldungen' }, { key: 'sperrliste', label: 'Sperrliste' },
  ],
  wirtschaft: [{ key: 'einstellungen', label: 'Einstellungen' }, { key: 'einnahmen', label: 'Einnahmen nach Rang' }, { key: 'vorlagen', label: 'Einsatzvorlagen' }],
  system: [
    { key: 'einstellungen', label: 'Spieleinstellungen' }, { key: 'wartung', label: 'Wartungsmodus' }, { key: 'warteschlange', label: 'Warteschlange', words: 'aufgaben hängen' },
    { key: 'backups', label: 'Backups und Straßendaten', words: 'sicherung wiederherstellen routing' }, { key: 'zuruecksetzen', label: 'Zurücksetzen', words: 'hard reset löschen', owner: true },
  ],
  server: [
    { key: 'dienste', label: 'Dienste', words: 'neustart' }, { key: 'auslastung', label: 'Auslastung', words: 'cpu speicher festplatte' }, { key: 'ki', label: 'KI', words: 'stimmen elevenlabs gemini groq' }, { key: 'discord', label: 'Discord', words: 'bot tiktok instagram gewinnspiel' },
    { key: 'mail', label: 'E-Mail', words: 'smtp strato' }, { key: 'anmeldung', label: 'Anmeldung', words: 'google login' }, { key: 'update', label: 'Updates', words: 'version' },
    { key: 'adresse', label: 'Domain und HTTPS', words: 'zertifikat' }, { key: 'google', label: 'Google', words: 'suchmaschine' }, { key: 'leistung', label: 'Speicher und Straßendaten', words: 'arbeitsspeicher region' },
    { key: 'protokolle', label: 'Protokolle', words: 'logs' },
  ],
} satisfies Partial<Record<PageKey, TabDef[]>>
export type TabbedPage = keyof typeof TABS

export interface Hit { page: PageKey; entry?: string; label: string; note: string }

const plain = (text: string) => text.toLowerCase().replaceAll('ß', 'ss').normalize('NFD').replace(/[\u0300-\u036f]/g, '')

/** Seiten und Reiter, die zu allen Wörtern der Suche passen. Treffer im Namen stehen vor denen in den Stichwörtern. */
export function findPages(text: string, allowed: Page[], owner: boolean): Hit[] {
  const words = plain(text).split(/\s+/).filter(Boolean)
  if (!words.length) return []
  const hits: { hit: Hit; weight: number }[] = []
  const check = (label: string, more: string, hit: Hit) => {
    const name = plain(label)
    const all = `${name} ${plain(more)}`
    if (words.every((w) => all.includes(w))) hits.push({ hit, weight: name.startsWith(words[0]!) ? 0 : words.every((w) => name.includes(w)) ? 1 : 2 })
  }
  for (const page of allowed) {
    const group = GROUPS.find((g) => g.pages.includes(page))!
    check(page.label, page.words ?? '', { page: page.key, label: page.label, note: group.label })
    for (const tab of (TABS as Partial<Record<PageKey, TabDef[]>>)[page.key] ?? []) {
      if (tab.owner && !owner) continue
      check(tab.label, `${tab.words ?? ''} ${page.label}`, { page: page.key, entry: tab.key, label: tab.label, note: page.label })
    }
  }
  return hits.sort((a, b) => a.weight - b.weight).slice(0, 8).map((h) => h.hit)
}
