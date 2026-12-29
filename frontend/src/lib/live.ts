import { Client } from '@stomp/stompjs'

export interface LiveHandlers<E> {
  connected: () => void
  disconnected: () => void
  event: (event: E) => void
}

export interface Live {
  stop: () => void
  /** Baut die Verbindung sofort neu auf, auch wenn der Browser die alte noch für offen hält. */
  renew: () => void
}

/** WebSocket-Verbindung mit automatischem Neuaufbau. Der Client lauscht nur, Aktionen laufen über REST. */
export function connectLive<E>(topics: string[], handlers: LiveHandlers<E>): Live {
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
  // stompjs meldet das Schließen auch dann noch, wenn hier längst niemand mehr zuhört oder schon eine neue Verbindung besteht.
  let stopped = false
  const client = new Client({
    brokerURL: `${scheme}://${location.host}/ws`,
    // Nach einem Neustart verbinden sich sonst alle Seiten im selben Augenblick.
    reconnectDelay: 2000 + Math.random() * 3000,
    heartbeatIncoming: 15_000,
    heartbeatOutgoing: 15_000,
    connectionTimeout: 10_000,
    // Eine tote Verbindung schließt Safari erst nach Minuten. So lange käme nichts an und würde nichts neu aufgebaut.
    discardWebsocketOnCommFailure: true,
    onConnect: () => {
      if (stopped) return
      const receive = (message: { body: string }) => {
        if (!stopped) handlers.event(JSON.parse(message.body) as E)
      }
      topics.forEach((topic) => client.subscribe(topic, receive))
      handlers.connected()
    },
    onWebSocketClose: () => {
      if (!stopped) handlers.disconnected()
    },
  })
  client.activate()
  return {
    stop: () => {
      stopped = true
      void client.deactivate()
    },
    renew: () => client.forceDisconnect(),
  }
}

/** Pause, nach der sich Listen nach einem Neuaufbau erneuern. Gestreut, damit nicht alle zugleich fragen. */
export const spread = () => 300 + Math.random() * 4700

/** Läuft die Seite so lange nicht, gilt die Verbindung als verloren. */
const ASLEEP_MS = 20_000
const TICK_MS = 2000

/**
 * Meldet, wenn die Seite wieder zu sehen ist. Tablets und Handys halten sie beim Sperren und beim App-Wechsel an und kappen
 * dabei die Verbindung, ohne dass die Seite davon erfährt.
 *
 * @param back `asleep`: Sie war so lange weg, dass die Verbindung neu aufgebaut werden muss.
 */
export function watchSleep(back: (asleep: boolean) => void): () => void {
  let seen = Date.now()
  const wake = (force = false) => {
    const asleep = force || Date.now() - seen > ASLEEP_MS
    seen = Date.now()
    back(asleep)
  }
  // Manchmal hält das Gerät die Seite an, ohne es zu melden. Dann fehlen hier Takte.
  const timer = setInterval(() => {
    if (document.hidden) return
    if (Date.now() - seen > ASLEEP_MS) wake()
    else seen = Date.now()
  }, TICK_MS)
  const visible = () => {
    if (document.hidden) seen = Date.now()
    else wake()
  }
  const online = () => wake(true)
  const restored = (e: PageTransitionEvent) => e.persisted && wake(true)
  document.addEventListener('visibilitychange', visible)
  window.addEventListener('online', online)
  window.addEventListener('pageshow', restored)
  return () => {
    clearInterval(timer)
    document.removeEventListener('visibilitychange', visible)
    window.removeEventListener('online', online)
    window.removeEventListener('pageshow', restored)
  }
}
