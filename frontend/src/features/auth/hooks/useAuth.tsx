import { App } from 'antd';
import {
  PropsWithChildren,
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { getErrorMessage } from '../../../lib/format';
import {
  AUTH_STORAGE_KEY,
  getAccessToken,
  registerSessionExpiredHandler,
  setAccessToken,
} from '../../../services/apiClient';
import {
  changePassword as changePasswordRequest,
  fetchCurrentSession,
  login as loginRequest,
  logoutSession,
  refreshSession,
} from '../api/authService';
import type {
  AuthSession,
  AuthTokenResponse,
  AuthUser,
  ChangePasswordPayload,
  LoginPayload,
} from '../types/auth.types';

interface AuthContextValue {
  user: AuthUser | null;
  isAuthenticated: boolean;
  isSessionReady: boolean;
  login: (payload: LoginPayload) => Promise<void>;
  changePassword: (payload: ChangePasswordPayload) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function readStoredProfile(): AuthSession | null {
  const rawValue = localStorage.getItem(AUTH_STORAGE_KEY);
  if (!rawValue) {
    return null;
  }

  try {
    const parsed = JSON.parse(rawValue) as Record<string, unknown>;
    if ('accessToken' in parsed) {
      // Strip any legacy token previously persisted in localStorage.
      const { accessToken: _removed, ...profile } = parsed;
      localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(profile));
      return profile as unknown as AuthSession;
    }
    return parsed as unknown as AuthSession;
  } catch {
    localStorage.removeItem(AUTH_STORAGE_KEY);
    return null;
  }
}

function storeProfile(session: AuthSession) {
  const profile: AuthSession = {
    userId: session.userId,
    tenantId: session.tenantId,
    tenantCode: session.tenantCode,
    username: session.username,
    fullName: session.fullName,
    roles: session.roles,
    permissions: session.permissions,
    mustChangePassword: session.mustChangePassword,
  };
  localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(profile));
  return profile;
}

function sameAuthorizationSnapshot(left: AuthSession, right: AuthSession) {
  return left.userId === right.userId
    && left.tenantId === right.tenantId
    && left.roles.join('|') === right.roles.join('|')
    && left.permissions.join('|') === right.permissions.join('|');
}

export function AuthProvider({ children }: PropsWithChildren) {
  const [initialProfile] = useState<AuthSession | null>(readStoredProfile);
  const [user, setUser] = useState<AuthUser | null>(initialProfile);
  const [hasToken, setHasToken] = useState<boolean>(() => Boolean(getAccessToken()));
  const [isSessionReady, setSessionReady] = useState(!initialProfile);
  const queryClient = useQueryClient();
  const { message } = App.useApp();
  const { t } = useTranslation();

  useEffect(() => {
    registerSessionExpiredHandler(() => {
      setAccessToken(null);
      setHasToken(false);
      setUser(null);
      queryClient.clear();
    });
    return () => registerSessionExpiredHandler(null);
  }, [queryClient]);

  useEffect(() => {
    if (!initialProfile) {
      return;
    }

    let cancelled = false;

    const restoreSession = async () => {
      try {
        let tokenResponse: AuthTokenResponse | null = null;
        if (!getAccessToken()) {
          tokenResponse = await refreshSession();
          if (cancelled) {
            return;
          }
          setAccessToken(tokenResponse.accessToken);
          setHasToken(true);
        }

        const session = tokenResponse ?? (await fetchCurrentSession());
        if (cancelled) {
          return;
        }

        if (!sameAuthorizationSnapshot(initialProfile, session)) {
          queryClient.clear();
        }
        const stored = storeProfile(session);
        setUser(stored);
        setHasToken(Boolean(getAccessToken()));
      } catch {
        if (!cancelled) {
          setAccessToken(null);
          setHasToken(false);
          setUser(null);
          localStorage.removeItem(AUTH_STORAGE_KEY);
        }
      } finally {
        if (!cancelled) {
          setSessionReady(true);
        }
      }
    };

    void restoreSession();

    return () => {
      cancelled = true;
    };
  }, [initialProfile, queryClient]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: Boolean(user && hasToken),
      isSessionReady,
      async login(payload) {
        try {
          const authResponse = await loginRequest(payload);
          queryClient.clear();
          setAccessToken(authResponse.accessToken);
          setHasToken(true);
          const profile = storeProfile(authResponse);
          setUser(profile);
        } catch (error) {
          message.error(getErrorMessage(error, t('errors.api.badCredentials')));
          throw error;
        }
      },
      async changePassword(payload) {
        try {
          const authResponse = await changePasswordRequest(payload);
          setAccessToken(authResponse.accessToken);
          setHasToken(true);
          const profile = storeProfile(authResponse);
          setUser(profile);
          message.success(t('auth.changePassword.success'));
        } catch (error) {
          message.error(getErrorMessage(error, t('common.somethingWentWrong')));
          throw error;
        }
      },
      logout() {
        void logoutSession().catch(() => {});
        setAccessToken(null);
        setHasToken(false);
        localStorage.removeItem(AUTH_STORAGE_KEY);
        queryClient.clear();
        setUser(null);
      },
    }),
    [hasToken, isSessionReady, message, queryClient, t, user],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
