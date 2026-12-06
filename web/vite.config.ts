import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const api = process.env.API_URL ?? 'http://20.89.225.51:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/trending': api,
      '/search': api,
      '/status': api,
      '/repos': api,
      '/feed.xml': api,
    },
  },
})
