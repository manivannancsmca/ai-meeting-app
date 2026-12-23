import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig(({ mode }) => {
  // Ports come from the project's single .env file.
  const env = loadEnv(mode, '..', '')
  return {
    plugins: [react(), tailwindcss()],
    server: {
      port: Number(env.FRONTEND_PORT || 5174),
      strictPort: true,
      // Same origin for the browser, so no CORS setup is needed.
      proxy: { '/api': `http://localhost:${env.BACKEND_PORT || 8090}` },
    },
  }
})
