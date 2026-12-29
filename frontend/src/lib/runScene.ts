import { DAY, GROUND, HEIGHT, meters, RUNNER, SHAPES, type Obstacle, type Run } from './runGame'

type Paint = CanvasRenderingContext2D
const RED = '#e3121b'
const DAYLIGHT = { sky: '#2b2e33', far: '#363a40', near: '#40454c', road: '#1b1d20', line: '#8a9099' }
const NIGHT = { sky: '#121315', far: '#1c1e21', near: '#26292d', road: '#0c0d0e', line: '#6b7078' }

/** Fester Zufall für die Häuser, damit sie beim Laufen gleich bleiben. */
const pick = (n: number, of: number) => Math.abs(Math.sin(n * 127.1) * 43758.5) % of

function box(g: Paint, color: string, x: number, y: number, w: number, h: number, round = 0) {
  g.fillStyle = color
  g.beginPath()
  g.roundRect(x, y, w, h, round)
  g.fill()
}

function houses(g: Paint, color: string, shift: number, width: number, span: number, low: number, high: number, lit: boolean) {
  const first = Math.floor(shift / span)
  for (let n = first; (n - first - 1) * span < width; n++) {
    const x = n * span - shift
    const tall = low + pick(n + span, high - low)
    box(g, color, x, GROUND - tall, span - 6, tall)
    if (!lit) continue
    for (let i = 0; i < 6; i++) if (pick(n * 7 + i, 1) > 0.6) box(g, '#c9a55a', x + 8 + (i % 2) * 18, GROUND - tall + 10 + Math.floor(i / 2) * 16, 7, 8)
  }
}

function runner(g: Paint, run: Run, still: boolean) {
  const { x } = RUNNER
  const foot = GROUND - run.y
  const air = run.y > 0
  const swing = air || still ? 0.6 : Math.sin(run.distance / 13)
  const tall = run.ducked ? RUNNER.ducked : RUNNER.height
  const top = foot - tall
  const hip = foot - (run.ducked ? 11 : 19)
  const lean = run.ducked ? 9 : 2
  g.lineCap = 'round'
  g.lineWidth = 7
  for (const side of [-1, 1]) {
    const reach = swing * side * 9
    g.strokeStyle = side < 0 ? '#4b4f55' : '#62676e'
    g.beginPath()
    g.moveTo(x + 12, hip)
    g.lineTo(x + 12 + reach, (hip + foot) / 2 + (air ? -3 : 0))
    g.lineTo(x + 10 + reach * 1.3, foot - 4 - Math.max(0, -reach) * 0.6)
    g.stroke()
    box(g, '#17181a', x + 6 + reach * 1.3, foot - 5 - Math.max(0, -reach) * 0.6, 12, 5, 2)
  }
  // Atemschutzgerät, Jacke mit Leuchtstreifen, Arm, Kopf mit Helm
  const chest = top + (run.ducked ? 8 : 15)
  box(g, '#d9b400', x - 1 + lean / 2, chest + 1, 7, Math.max(8, hip - chest - 3), 3)
  box(g, '#6f757d', x + 4 + lean / 2, chest, 16, hip - chest + 3, 4)
  box(g, '#e8ff3a', x + 4 + lean / 2, hip - 4, 16, 3)
  g.strokeStyle = '#8b929b'
  g.lineWidth = 5
  g.beginPath()
  g.moveTo(x + 12 + lean / 2, chest + 4)
  g.lineTo(x + 17 + lean / 2 - swing * 7, chest + 11)
  g.lineTo(x + 24 + lean / 2 - swing * 7, chest + 7)
  g.stroke()
  box(g, '#e7b48f', x + 11 + lean, top + 6, 12, 9, 4)
  g.fillStyle = RED
  g.beginPath()
  g.arc(x + 15 + lean, top + 8, 9, Math.PI, 0)
  g.fill()
  box(g, RED, x + 4 + lean, top + 6, 24, 3, 1.5)
  box(g, '#fff', x + 13 + lean, top + 1, 4, 4, 1)
}

function cone(g: Paint, x: number) {
  g.fillStyle = '#f26a1b'
  g.beginPath()
  g.moveTo(x + 7, GROUND - 26)
  g.lineTo(x + 11, GROUND - 26)
  g.lineTo(x + 16, GROUND - 3)
  g.lineTo(x + 2, GROUND - 3)
  g.fill()
  box(g, '#fff', x + 5, GROUND - 17, 8, 5)
  box(g, '#c9500d', x, GROUND - 4, 18, 4, 1)
}

function obstacle(g: Paint, o: Obstacle, spin: number) {
  const { width, height } = SHAPES[o.kind]
  const top = GROUND - o.lift - height
  if (o.kind === 'cone') cone(g, o.x)
  else if (o.kind === 'cones') [0, 26].forEach((by) => cone(g, o.x + by))
  else if (o.kind === 'hydrant') {
    box(g, '#a90d14', o.x + 1, GROUND - 5, 18, 5, 1)
    box(g, RED, o.x + 4, top + 6, 12, height - 8, 2)
    box(g, RED, o.x + 2, top, 16, 9, 4)
    box(g, '#d7dadd', o.x, top + 13, 20, 6, 2)
  } else if (o.kind === 'barrier') {
    box(g, '#8a9099', o.x + 4, top + 6, 4, height - 6)
    box(g, '#8a9099', o.x + width - 8, top + 6, 4, height - 6)
    for (const y of [top, top + 17]) {
      box(g, '#fff', o.x, y, width, 10, 1)
      for (let i = 0; i < 2; i++) box(g, RED, o.x + 3 + i * 14, y, 8, 10)
    }
  } else {
    box(g, '#c3c8ce', o.x + 11, top + 4, 18, 9, 4)
    box(g, '#8a9099', o.x + 2, top + 5, 36, 3, 1)
    const blade = 5 + Math.abs(Math.sin(spin / 9)) * 6
    for (const x of [o.x + 5, o.x + 35]) box(g, '#eceef0', x - blade, top, blade * 2, 2, 1)
    box(g, RED, o.x + 18, top + 13, 4, 3, 1)
  }
}

/** @param still ohne vorbeiziehenden Hintergrund, für alle, die weniger Bewegung wünschen */
export function paint(g: Paint, run: Run, width: number, still: boolean) {
  const dark = Math.floor(meters(run) / DAY) % 2 === 1
  const colors = dark ? NIGHT : DAYLIGHT
  box(g, colors.sky, 0, 0, width, HEIGHT)
  if (dark) for (let i = 0; i < 24; i++) box(g, '#7d838b', pick(i, width), pick(i + 50, 90), 2, 2)
  houses(g, colors.far, still ? 0 : run.distance * 0.08, width, 74, 50, 120, false)
  houses(g, colors.near, still ? 0 : run.distance * 0.22, width, 58, 24, 74, dark)
  box(g, colors.road, 0, GROUND, width, HEIGHT - GROUND)
  box(g, colors.line, 0, GROUND, width, 2)
  for (let x = -(run.distance % 70); x < width; x += 70) box(g, colors.line, x, GROUND + 18, 34, 3)
  run.obstacles.forEach((o) => obstacle(g, o, run.distance))
  runner(g, run, still && run.distance === 0)
}
