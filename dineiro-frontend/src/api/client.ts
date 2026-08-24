// API client (S8 — §8.5, §8.6, ADR-001): a single Axios instance.
// VITE_BACKEND_MODE=local → no token; =remote → JWT from localStorage('authToken').
import axios from 'axios';

export const apiBaseUrl =
  import.meta.env.VITE_BACKEND_MODE === 'remote'
    ? import.meta.env.VITE_API_URL
    : '/api'; // local dev: Vite proxies /api to the Spring Boot API (:8080)

export const apiClient = axios.create({ baseURL: apiBaseUrl });

// Conditional JWT interceptor (spec §8.2/8.5): token attached ONLY in remote mode
apiClient.interceptors.request.use((config) => {
  const mode = import.meta.env.VITE_BACKEND_MODE;
  if (mode === 'remote') {
    const token = localStorage.getItem('authToken');
    if (token) config.headers.Authorization = `Bearer ${token}`;
  }
  // In 'local' mode no token is attached (FR08: no login locally)
  return config;
});
