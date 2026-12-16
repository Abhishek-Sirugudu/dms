export interface AuthSession {
  userId: number;
  tenantId: number;
  tenantCode?: string;
  username: string;
  fullName: string;
  roles: string[];
  permissions: string[];
  mustChangePassword?: boolean;
}

export interface AuthUser extends AuthSession {
  accessToken?: string;
}

export interface AuthTokenResponse extends AuthSession {
  accessToken: string;
}

export interface LoginPayload {
  tenantCode?: string;
  username: string;
  password: string;
}

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
}
