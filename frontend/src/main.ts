import '@fontsource/exo-2/latin-800-italic.css'
import '@fontsource/barlow/latin-400.css'
import '@fontsource/barlow/latin-600.css'
import '@fontsource/saira-condensed/latin-700.css'
import 'leaflet/dist/leaflet.css'
import 'leaflet.markercluster/dist/MarkerCluster.css'
import './styles/base.css'
import { createPinia } from 'pinia'
import { createApp } from 'vue'
import App from './App.vue'
import { retryImages } from './lib/images'
import { applyMotion } from './lib/motion'
import { applyQuality } from './lib/quality'

applyQuality()
applyMotion()
retryImages()
createApp(App).use(createPinia()).mount('#app')
