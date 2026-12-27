import { ref } from 'vue'
import { viewedPlayer } from './api'
import { secondRole } from './second'

/** Hinweise des Browsers, wenn das Spiel gerade nicht zu sehen ist. Gilt je Gerät. */
export const supported = typeof Notification !== 'undefined'
export const notices = ref(supported && localStorage.getItem('desktopNotices') === 'on' && Notification.permission === 'granted')

/** @returns false, wenn der Browser es nicht erlaubt */
export async function setNotices(on: boolean): Promise<boolean> {
  if (on && supported && Notification.permission !== 'granted' && (await Notification.requestPermission()) !== 'granted') {
    notices.value = false
    localStorage.setItem('desktopNotices', 'off')
    return false
  }
  notices.value = on && supported
  localStorage.setItem('desktopNotices', notices.value ? 'on' : 'off')
  return notices.value === on
}

/** So lange kommt zum selben Thema kein zweiter Hinweis, sonst nervt ein voller Einsatzabend. */
const PAUSE_MS = 20_000
const last = new Map<string, number>()

/** @param topic gleiche Themen ersetzen sich gegenseitig */
export function notifyHidden(topic: string, title: string, body: string, open?: () => void) {
  if (!notices.value || viewedPlayer || secondRole || !document.hidden || Date.now() - (last.get(topic) ?? 0) < PAUSE_MS) return
  last.set(topic, Date.now())
  try {
    const notice = new Notification(title, { body, tag: `leitstelle-${topic}`, icon: '/favicon.svg' })
    notice.onclick = () => {
      window.focus()
      notice.close()
      open?.()
    }
  } catch {
    // Manche Handys erlauben Hinweise nur aus einem Service Worker.
    void setNotices(false)
  }
}
