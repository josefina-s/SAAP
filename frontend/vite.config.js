import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      // Durante el desarrollo, el frontend (localhost:5173) llama a /api
      // y Vite la redirige al backend de Spring Boot en localhost:8080.
      // Para probar contra otro backend (por ejemplo uno descartable) se usa SAAP_API_PROXY.
      '/api': process.env.SAAP_API_PROXY || 'http://localhost:8080',
    },
  },
})
