import {
  Navigate,
  Outlet,
  useLocation,
} from 'react-router-dom';
import { CHANGE_PASSWORD_PATH, useAuth } from '../../features/auth';
import { AppLayout } from '../layouts';

export function ProtectedRoute() {
  const { isAuthenticated, isSessionReady, user } = useAuth();
  const location = useLocation();

  if (!isSessionReady) {
    return null;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (user?.mustChangePassword && location.pathname !== CHANGE_PASSWORD_PATH) {
    return <Navigate to={CHANGE_PASSWORD_PATH} replace />;
  }

  return (
    <AppLayout>
      <Outlet />
    </AppLayout>
  );
}
