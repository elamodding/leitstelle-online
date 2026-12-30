// Zeichnet die Symbole, prüft das Plugin mit den Regeln von Elgato und packt es unter dem Namen, den das Spiel zum Herunterladen anbietet.
import { execFileSync } from 'node:child_process'
import { mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs'
import { draw, symbol } from '../src/face.ts'
import { DIALS, KEYS } from '../src/keys.ts'

const id = 'de.leitstelle-live.spiel'
const folder = `${id}.sdPlugin`
const version = `${readFileSync('../VERSION', 'utf8').trim().split(/[-+]/)[0]}.0`

rmSync(`${folder}/imgs/keys`, { recursive: true, force: true })
mkdirSync(`${folder}/imgs/keys`, { recursive: true })
for (const [name, { label, icon }] of Object.entries({ ...KEYS, ...DIALS })) {
  // Die Liste in der App verlangt einfarbige weiße Symbole.
  writeFileSync(`${folder}/imgs/keys/${name.toLowerCase()}-icon.svg`, symbol(icon, 20, '#ffffff'))
  writeFileSync(`${folder}/imgs/keys/${name.toLowerCase()}.svg`, name in DIALS ? symbol(icon, 72, '#e3121b') : draw({ label, icon }))
}
writeFileSync(`${folder}/imgs/keys/category.svg`, symbol('alarm', 28, '#ffffff'))

rmSync('dist', { recursive: true, force: true })
const manifest = readFileSync(`${folder}/manifest.json`)
try {
  execFileSync('npx', ['--no-install', 'streamdeck', 'pack', folder, '--output', 'dist', '--version', version, '--no-update-check', '--force'], { stdio: 'inherit' })
} finally {
  // Das Packen trägt die Version in die Datei ein. Im Repository bleibt sie unverändert.
  writeFileSync(`${folder}/manifest.json`, manifest)
}
renameSync(`dist/${id}.streamDeckPlugin`, 'dist/leitstelle-live.streamDeckPlugin')
