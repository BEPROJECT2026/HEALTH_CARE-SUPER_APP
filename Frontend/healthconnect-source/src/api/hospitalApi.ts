import { apiClient, executeWithFallback } from './axios';
import { ApiResponse, Hospital } from '../types';
import { mockHospitals } from '../data/mockData';

// The live API sends null for a hospital with no bed counts yet; the pages expect numbers.
const count = (value: unknown) => (typeof value === 'number' && Number.isFinite(value) ? value : 0);

export function normalizeHospital(raw: Hospital): Hospital {
  const beds = (raw?.bedAvailability ?? {}) as Partial<Hospital['bedAvailability']>;
  return {
    ...raw,
    specializations: Array.isArray(raw?.specializations) ? raw.specializations : [],
    hasEmergency: Boolean(raw?.hasEmergency),
    hasICU: Boolean(raw?.hasICU),
    bedAvailability: {
      icuAvailable: count(beds.icuAvailable),
      icuTotal: count(beds.icuTotal),
      generalAvailable: count(beds.generalAvailable),
      generalTotal: count(beds.generalTotal),
      emergencyAvailable: count(beds.emergencyAvailable),
      emergencyTotal: count(beds.emergencyTotal),
    },
  };
}

const normalizeList = (response: ApiResponse<Hospital[]>): ApiResponse<Hospital[]> => ({
  ...response,
  data: Array.isArray(response?.data) ? response.data.map(normalizeHospital) : [],
});

export const hospitalApi = {
  getHospitals: async (filter?: {
    specialization?: string;
    emergencyOnly?: boolean;
    icuOnly?: boolean;
    searchQuery?: string;
    search?: string;
  }): Promise<ApiResponse<Hospital[]>> => {
    return normalizeList(await executeWithFallback(
      () => apiClient.get('/api/v1/hospitals', { params: filter }),
      () => {
        let list = [...mockHospitals];
        if (!filter) return list;
        const query = filter.search || filter.searchQuery;
        if (query) {
          const q = query.toLowerCase();
          list = list.filter((h) => h.name.toLowerCase().includes(q) || h.address.toLowerCase().includes(q));
        }
        if (filter.specialization && filter.specialization !== 'ALL') {
          list = list.filter((h) =>
            h.specializations.some((s) => s.toLowerCase().includes(filter.specialization!.toLowerCase()))
          );
        }
        if (filter.emergencyOnly) {
          list = list.filter((h) => h.hasEmergency);
        }
        if (filter.icuOnly) {
          list = list.filter((h) => (h.bedAvailability?.icuAvailable ?? 0) > 0);
        }
        return list;
      },
      'Hospitals retrieved'
    ));
  },

  getHospitalById: async (id: string): Promise<ApiResponse<Hospital>> => {
    const response = await executeWithFallback(
      () => apiClient.get(`/api/v1/hospitals/${id}`),
      () => {
        const found = mockHospitals.find((h) => h.id === id);
        if (!found) throw new Error('Hospital unavailable.');
        return found;
      },
      'Hospital details retrieved'
    );
    return response?.data ? { ...response, data: normalizeHospital(response.data) } : response;
  },
};

