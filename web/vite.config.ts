import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const api = process.env.API_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/trending': api,
      '/search': api,
      '/status': api,
      '/repos': api,
      '/feed.xml': api,
      '/picks': api,
      '/chronicle': api,
    },
  },
})
