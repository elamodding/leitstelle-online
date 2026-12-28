import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import type { ViteDevServer } from 'vite'
import { defineConfig } from 'vitest/config'

const root = fileURLToPath(new URL('..', import.meta.url))

/** Entwicklung: `http://forum.localhost:5173` zeigt das Forum und `http://wiki.localhost:5173` das Wiki, so wie auf dem Server die eigenen Adressen. */
const subsites = {
  name: 'subsites',
  configureServer(server: ViteDevServer) {
    server.middlewares.use((request, _response, next) => {
      const page = /^(forum|wiki|news|donation)\./.exec(request.headers.host ?? '')?.[1]
      if (page && request.headers.accept?.includes('text/html') && !request.url?.startsWith('/api/')) request.url = `/${page}.html`
      next()
    })
  },
}

export default defineConfig({
  plugins: [subsites, vue()],
  build: { rollupOptions: { input: ['index.html', 'forum.html', 'wiki.html', 'news.html', 'donation.html'] } },
  resolve: { alias: { '@': `${root}/frontend/src`, '@seed': `${root}/seed`, '@branding': `${root}/assets/branding` } },
  assetsInclude: ['**/*.geojson'],
  server: {
    fs: { allow: [root] },
    // Entwicklung: Backend läuft lokal auf 8080. Kacheln kommen dann direkt von OpenStreetMap.
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080', xfwd: true },
      '/ws': { target: 'http://127.0.0.1:8080', ws: true, xfwd: true },
      '/relief': { target: 'https://s3.amazonaws.com', changeOrigin: true, rewrite: (path) => path.replace(/^\/relief/, '/elevation-tiles-prod/terrarium') },
      '/stadt': { target: 'https://tiles.openfreemap.org', changeOrigin: true, rewrite: (path) => path.replace(/^\/stadt\.json/, '/planet').replace(/^\/stadt/, '/planet') },
      '/tiles': {
        target: 'https://tile.openstreetmap.org',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/tiles/, ''),
      },
    },
  },
  test: { environment: 'node', include: ['tests/**/*.test.ts'] },
})
