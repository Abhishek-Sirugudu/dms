import { apiClient, unwrapResponse } from '../../../services/apiClient';
import type {
  AuthSession,
  AuthTokenResponse,
  ChangePasswordPayload,
  LoginPayload,
} from '../types/auth.types';

export async function login(payload: LoginPayload) {
  return unwrapResponse<AuthTokenResponse>(apiClient.post('/auth/login', payload));
}

export async function refreshSession() {
  return unwrapResponse<AuthTokenResponse>(apiClient.post('/auth/refresh', {}));
}

export async function logoutSession() {
  return unwrapResponse<void>(apiClient.post('/auth/logout', {}));
}

export async function changePassword(payload: ChangePasswordPayload) {
  return unwrapResponse<AuthTokenResponse>(apiClient.post('/auth/change-password', payload));
}

export async function fetchCurrentSession() {
  return unwrapResponse<AuthSession>(apiClient.get('/auth/me'));
}
