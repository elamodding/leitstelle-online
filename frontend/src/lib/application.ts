import type { ApplicationState, ApplicationView } from './types'

/** So heißt der Stand für die Person, die sich beworben hat. */
export const APPLICATION_STATE: Record<ApplicationState, string> = { NEW: 'Eingegangen', REVIEW: 'Wird geprüft', ACCEPTED: 'Angenommen', REJECTED: 'Abgelehnt' }

export const undecided = (state: ApplicationState) => state === 'NEW' || state === 'REVIEW'

/** Was zum Absenden noch fehlt, leer, wenn alles da ist. */
export function missing(view: ApplicationView, post: string, answers: Record<string, string>, oldEnough: boolean): string {
  if (!view.posts.some((p) => p.key === post)) return 'Wähle einen Posten'
  const open = view.questions.filter((q) => q.required && !answers[q.key]?.trim()).length
  if (open) return open === 1 ? 'Eine Pflichtfrage ist noch offen' : `${open} Pflichtfragen sind noch offen`
  if (!Object.values(answers).some((a) => a.trim())) return 'Beantworte mindestens eine Frage'
  return view.minAge && !oldEnough ? 'Bestätige dein Alter' : ''
}

const BROUGHT = 'teamApplication'
/** Der Link `/?bewerben` führt direkt zum Formular. Gemerkt übersteht er auch eine Anmeldung über Discord oder Google. */
export function rememberApply(search: string, store: Pick<Storage, 'setItem'> = sessionStorage) {
  if (new URLSearchParams(search).has('bewerben')) store.setItem(BROUGHT, '1')
}
export function takeApply(): boolean {
  const wanted = sessionStorage.getItem(BROUGHT) === '1'
  sessionStorage.removeItem(BROUGHT)
  if (wanted && new URLSearchParams(location.search).has('bewerben')) history.replaceState(history.state, '', location.pathname)
  return wanted
}
