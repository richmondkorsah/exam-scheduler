import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import path from 'node:path'
import { defineConfig } from 'vite'

/**
 * Where `npm run dev` sends API calls. The backend's own default port unless
 * BACKEND_URL says otherwise, e.g. a second backend on another port while the
 * first is busy: BACKEND_URL=http://localhost:18080 npm run dev
 */
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: { '@': path.resolve(import.meta.dirname, './src') },
  },
  server: {
    proxy: {
      '/timetable': { target: backend, changeOrigin: true },
      '/registration': { target: backend, changeOrigin: true },
    },
  },
})
