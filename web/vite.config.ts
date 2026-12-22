import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

// In development the API runs separately (Docker Compose or java -jar) on port 8080;
// requests to /api are passed on to it, so the browser sees one origin, as behind nginx.
// The Host header must stay the browser's: the API compares it with the Origin of a POST,
// and a mismatch looks like a cross-origin request (403).
const apiTarget = process.env.VELOROUTE_API ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  // MapLibre GL alone is about 800 KB minified; one chunk is fine for this app.
  build: { chunkSizeWarningLimit: 1200 },
  server: {
    port: 5173,
    proxy: { '/api': { target: apiTarget, changeOrigin: false } },
  },
  test: {
    environment: 'node',
  },
});
