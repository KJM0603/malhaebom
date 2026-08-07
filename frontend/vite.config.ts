import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const backendProxyTarget = env.BACKEND_PROXY_TARGET || 'http://localhost:8080';
  const allowedHosts = (env.VITE_ALLOWED_HOSTS || '')
    .split(',')
    .map((host) => host.trim())
    .filter(Boolean);

  return {
    define: {
      global: 'globalThis',
    },
    plugins: [react()],
    build: {
      rollupOptions: {
        output: {
          manualChunks(id) {
            if (id.includes('node_modules/livekit-client')) {
              return 'livekit';
            }
            if (
              id.includes('node_modules/react-router-dom') ||
              id.includes('node_modules/react-dom') ||
              id.includes('node_modules/react/') ||
              id.includes('node_modules/styled-components')
            ) {
              return 'vendor';
            }
          },
        },
      },
    },
    server: {
      host: '0.0.0.0',
      allowedHosts,
      proxy: {
        '/api': {
          target: backendProxyTarget,
          changeOrigin: true,
        },
        '/ws': {
          target: backendProxyTarget,
          changeOrigin: true,
          ws: true,
        },
      },
    },
  };
});
