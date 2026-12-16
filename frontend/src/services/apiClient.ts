import axios, { AxiosHeaders, type InternalAxiosRequestConfig } from 'axios';
import { i18n } from '../i18n';
import { ApiResponse } from '../types';

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api';
export const AUTH_STORAGE_KEY = 'dms-lite-auth';

let inMemoryAccessToken: string | null = null;
let refreshInFlight: Promise<string> | null = null;
let onSessionExpiredCallback: (() => void) | null = null;

export function setAccessToken(token: string | null) {
  inMemoryAccessToken = token;
}

export function getAccessToken() {
  return inMemoryAccessToken;
}

export function registerSessionExpiredHandler(handler: (() => void) | null) {
  onSessionExpiredCallback = handler;
}

export const apiClient = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15_000,
  withCredentials: true,
});

apiClient.interceptors.request.use((config) => {
  config.headers['Accept-Language'] = i18n.language || 'en';
  if (inMemoryAccessToken) {
    config.headers.Authorization = `Bearer ${inMemoryAccessToken}`;
  }
  return config;
});

type RetryableConfig = InternalAxiosRequestConfig & { _retry?: boolean };

function isAuthLifecycleEndpoint(url?: string) {
  if (!url) {
    return false;
  }
  return url.includes('/auth/login')
    || url.includes('/auth/refresh')
    || url.includes('/auth/logout');
}

async function performSingleFlightRefresh(): Promise<string> {
  if (!refreshInFlight) {
    refreshInFlight = axios
      .post<ApiResponse<{ accessToken: string }>>(
        `${API_BASE_URL}/auth/refresh`,
        {},
        {
          timeout: 15_000,
          withCredentials: true,
          headers: { 'Accept-Language': i18n.language || 'en' },
        },
      )
      .then((response) => {
        const payload = response.data.data as {
          accessToken: string;
          userId: number;
          tenantId: number;
          tenantCode?: string;
          username: string;
          fullName: string;
          roles: string[];
          permissions: string[];
          mustChangePassword?: boolean;
        };
        setAccessToken(payload.accessToken);
        const { accessToken: _ignored, ...profile } = payload;
        localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(profile));
        return payload.accessToken;
      })
      .finally(() => {
        refreshInFlight = null;
      });
  }
  return refreshInFlight;
}

apiClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const originalRequest = error?.config as RetryableConfig | undefined;
    const status = error?.response?.status;

    if (
      status === 401
      && originalRequest
      && !originalRequest._retry
      && !isAuthLifecycleEndpoint(originalRequest.url)
    ) {
      originalRequest._retry = true;
      try {
        const nextToken = await performSingleFlightRefresh();
        const headers = AxiosHeaders.from(originalRequest.headers);
        headers.set('Authorization', `Bearer ${nextToken}`);
        originalRequest.headers = headers;
        return apiClient(originalRequest);
      } catch {
        setAccessToken(null);
        localStorage.removeItem(AUTH_STORAGE_KEY);
        onSessionExpiredCallback?.();
        if (!window.location.pathname.startsWith('/login')) {
          window.location.assign('/login');
        }
        return Promise.reject(error);
      }
    }

    if (status === 401 && !isAuthLifecycleEndpoint(originalRequest?.url)) {
      setAccessToken(null);
      localStorage.removeItem(AUTH_STORAGE_KEY);
      onSessionExpiredCallback?.();
      if (!window.location.pathname.startsWith('/login')) {
        window.location.assign('/login');
      }
    }

    if (error?.response?.data instanceof Blob) {
      try {
        const text = await error.response.data.text();
        error.response.data = JSON.parse(text);
      } catch {
        // Keep original Blob when the error payload is not JSON.
      }
    }

    return Promise.reject(error);
  },
);

export async function unwrapResponse<T>(promise: Promise<{ data: ApiResponse<T> }>) {
  const response = await promise;
  return response.data.data;
}
