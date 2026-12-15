import { apiClient, unwrapResponse } from '../../../services/apiClient';
import { PageResponse } from '../../../types';
import { AuditLog } from '../types/audit.types';

export async function fetchAuditLogs(page = 0, size = 50) {
  return unwrapResponse<PageResponse<AuditLog>>(
    apiClient.get('/audit-logs', { params: { page, size } }),
  );
}
