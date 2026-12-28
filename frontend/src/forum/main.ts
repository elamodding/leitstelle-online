import '@fontsource/exo-2/latin-800-italic.css'
import '@fontsource/barlow/latin-400.css'
import '@fontsource/barlow/latin-600.css'
import '@fontsource/saira-condensed/latin-700.css'
import '../styles/base.css'
import '@/site/site.css'
import { createApp } from 'vue'
import ForumApp from './ForumApp.vue'
import { startRouter } from './router'

startRouter()
createApp(ForumApp).mount('#app')
