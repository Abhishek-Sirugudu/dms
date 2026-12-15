import { useQuery } from '@tanstack/react-query';
import { fetchAllPages } from '../../../lib/fetchAllPages';
import { queryKeys } from '../../../lib/queryKeys';
import { fetchAuditLogs } from '../api/auditService';

export function useAuditLogs() {
  return useQuery({
    queryKey: queryKeys.auditLogs,
    queryFn: async () => {
      const logs = await fetchAllPages(fetchAuditLogs);
      return logs.map((log) => ({
        ...log,
        actorName: log.actorName || (log.actorId ? `User #${log.actorId}` : 'System'),
      }));
    },
  });
}
