import { request } from './lib/api'

/** Das Forum hat eine eigene Adresse und bittet das Spiel um die Anmeldung, siehe ForumLogin im Backend. */
interface Wish { path: string; state: string; at: number }
const KEY = 'forum-wunsch'
/** Reicht auch für den Umweg über Google oder Discord. */
const VALID_MS = 15 * 60_000

export function rememberForum(query: string): boolean {
  const q = new URLSearchParams(query)
  const [path, state] = [q.get('forum'), q.get('state')]
  if (path === null || !state) return false
  sessionStorage.setItem(KEY, JSON.stringify({ path, state, at: Date.now() } satisfies Wish))
  return true
}
export function forumWish(): Wish | null {
  try {
    const wish = JSON.parse(sessionStorage.getItem(KEY) ?? 'null') as Wish | null
    return wish && Date.now() - wish.at < VALID_MS ? wish : null
  } catch { return null }
}
/**
 * @param staff Teammitglied: Kennt der Admin-Bereich dieses Gerät, gilt die Bestätigung auch im Forum.
 * @returns Adresse, zu der es geht. Jeder Wunsch gilt nur einmal.
 */
export async function answerForum(wish: Wish, staff: boolean): Promise<string> {
  sessionStorage.removeItem(KEY)
  if (staff) await request('GET', '/api/v1/admin/session').catch(() => undefined)
  return (await request<{ url: string }>('POST', '/api/v1/forum/code', { state: wish.state, path: wish.path })).url
}
