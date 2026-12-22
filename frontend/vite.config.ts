import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

const root = fileURLToPath(new URL('..', import.meta.url))

export default defineConfig({
  plugins: [vue()],
  resolve: { alias: { '@': `${root}/frontend/src`, '@seed': `${root}/seed`, '@branding': `${root}/assets/branding` } },
  assetsInclude: ['**/*.geojson'],
  server: {
    fs: { allow: [root] },
    // Entwicklung: Backend läuft lokal auf 8080. Kacheln kommen dann direkt von OpenStreetMap.
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080', xfwd: true },
      '/ws': { target: 'http://127.0.0.1:8080', ws: true, xfwd: true },
      '/tiles': {
        target: 'https://tile.openstreetmap.org',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/tiles/, ''),
      },
    },
  },
  test: { environment: 'node', include: ['tests/**/*.test.ts'] },
})
