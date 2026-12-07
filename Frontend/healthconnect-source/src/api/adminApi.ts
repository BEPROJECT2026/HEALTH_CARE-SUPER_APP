import { apiClient, executeWithFallback } from './axios';
import type { ApiResponse } from '../types';
import {
  facilityPayload, type AdminUser, type FacilityDraft, type FacilitySummary, type PendingHospital,
} from '../lib/adminRules';
import {
  demoCreateFacility, demoFindUsers, demoPendingHospitals, demoSetHospital, demoUpdateUser,
} from '../lib/adminDemo';

type RawHospital = Omit<PendingHospital, 'id'> & { id: string | number };

const toHospital = (raw: RawHospital): PendingHospital => ({ ...raw, id: String(raw.id) });

/** Administrator endpoints under /api/v1/admin (AdminController, AdminHospitalController). */
export const adminApi = {
  findUsers: (email: string): Promise<ApiResponse<AdminUser[]>> => executeWithFallback(
    () => apiClient.get('/api/v1/admin/users', { params: { email: email.trim() } }),
    () => demoFindUsers(email),
    'Users retrieved',
  ),

  setRole: (id: string, role: string): Promise<ApiResponse<AdminUser>> => executeWithFallback(
    () => apiClient.patch(`/api/v1/admin/users/${encodeURIComponent(id)}/role`, { role }),
    () => demoUpdateUser(id, { role: role as AdminUser['role'] }),
    'Role updated',
  ),

  setActive: (id: string, active: boolean): Promise<ApiResponse<AdminUser>> => executeWithFallback(
    () => apiClient.patch(`/api/v1/admin/users/${encodeURIComponent(id)}/status`, { active }),
    () => demoUpdateUser(id, { active }),
    active ? 'Account enabled' : 'Account disabled',
  ),

  pendingHospitals: async (): Promise<ApiResponse<PendingHospital[]>> => {
    const response = await executeWithFallback<RawHospital[]>(
      () => apiClient.get('/api/v1/admin/hospitals/pending'),
      () => demoPendingHospitals(),
      'Pending hospitals retrieved',
    );
    return { ...response, data: response.data.map(toHospital) };
  },

  verifyHospital: async (id: string): Promise<ApiResponse<PendingHospital>> => {
    const response = await executeWithFallback<RawHospital>(
      () => apiClient.patch(`/api/v1/admin/hospitals/${encodeURIComponent(id)}/verify`),
      () => demoSetHospital(id, { verified: true }),
      'Hospital verified',
    );
    return { ...response, data: toHospital(response.data) };
  },

  deactivateHospital: async (id: string): Promise<ApiResponse<PendingHospital>> => {
    const response = await executeWithFallback<RawHospital>(
      () => apiClient.patch(`/api/v1/admin/hospitals/${encodeURIComponent(id)}/deactivate`),
      () => demoSetHospital(id, { active: false }),
      'Hospital deactivated',
    );
    return { ...response, data: toHospital(response.data) };
  },

  createFacility: (draft: FacilityDraft): Promise<ApiResponse<FacilitySummary>> => executeWithFallback(
    () => apiClient.post(draft.kind === 'PHARMACY' ? '/api/v1/admin/pharmacies' : '/api/v1/admin/blood-banks', facilityPayload(draft)),
    () => demoCreateFacility(draft),
    'Facility created',
  ),
};
