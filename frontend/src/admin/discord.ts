/** Hilfen für die Seiten des Discord-Bots. */

export interface RoleLook { name: string; color: string }

/** „🚒 Feuerwehr #E53935“ in Name und Farbe, ohne Farbe schwarz. */
export function splitRole(line: string): RoleLook {
  // Leerzeichen am Ende und ein leeres Feld bleiben, sonst ließe sich der Name nicht tippen.
  const match = /^(.*) (#[0-9a-f]{6})\s*$/i.exec(line)
  return match ? { name: match[1]!, color: match[2]!.toLowerCase() } : { name: line, color: '#000000' }
}
export const joinRole = ({ name, color }: RoleLook) => `${name} ${color.toUpperCase()}`

/** Listen, die als Text mit einem Eintrag je Zeile bearbeitet werden. */
export const LINES = {
  text: (list: string[]) => list.join('\n'),
  list: (text: string) => text.split('\n').map((l) => l.trim()).filter(Boolean),
}

export const ROLE_GROUPS = [
  { label: 'Bot', roles: [{ key: 'bot', label: 'Eigene Rolle des Bots' }] },
  { label: 'Team', roles: [
    { key: 'sep:team', label: 'Überschrift' }, { key: 'staff:lead', label: 'Leitung' }, { key: 'staff:mod', label: 'Moderation' }, { key: 'staff:support', label: 'Support' },
  ] },
  { label: 'Spielkonto', roles: [
    { key: 'sep:game', label: 'Überschrift' }, { key: 'linked', label: 'Verknüpft' }, { key: 'unlinked', label: 'Nicht verknüpft' },
    { key: 'sep:levels', label: 'Überschrift der Stufen' },
  ] },
  { label: 'Verbünde', roles: [{ key: 'sep:alliances', label: 'Überschrift der Verbünde' }, { key: 'sep:allyranks', label: 'Überschrift der Verbandsränge' }] },
  { label: 'Interessen und Benachrichtigungen', roles: [
    { key: 'sep:picks', label: 'Überschrift der Rollen zur Wahl' }, { key: 'sep:pings', label: 'Überschrift der Benachrichtigungen' },
    { key: 'ping:news', label: 'Neuigkeiten' }, { key: 'ping:updates', label: 'Updates' },
    { key: 'ping:events', label: 'Events' }, { key: 'ping:globals', label: 'Großschadenslagen' }, { key: 'ping:tiktok', label: 'TikTok' }, { key: 'ping:instagram', label: 'Instagram' },
  ] },
]

/** Rollen, die eine Benachrichtigung bekommen können. */
export const PINGS = ['ping:news', 'ping:updates', 'ping:events', 'ping:globals', 'ping:tiktok', 'ping:instagram']

/** Name eines TikTok-Accounts aus „@name“ oder einem Link zum Profil. */
export function tiktokName(typed: string): string {
  const text = typed.trim()
  return (/tiktok\.com\/@([\w.]+)/i.exec(text)?.[1] ?? text.replace(/^@/, ''))
}
