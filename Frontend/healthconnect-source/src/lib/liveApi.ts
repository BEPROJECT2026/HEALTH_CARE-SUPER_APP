import { apiClient } from '../api/axios';
import { errorMessage } from './request';
import type { ApiResponse } from '../types';

/** Unwraps the backend's { success, data } envelope and turns failures into readable errors. */
export async function liveCall<T>(request: () => Promise<{ data: ApiResponse<T> }>): Promise<T> {
  try {
    const response = await request();
    if (!response.data.success) throw { response: { data: response.data } };
    return response.data.data;
  } catch (error) {
    // Prefer the field-level reason (e.g. "Consent can last at most one year") over the generic summary.
    const details = (error as { response?: { data?: { error?: { details?: Record<string, string> } } } })?.response?.data?.error?.details;
    const first = details && Object.values(details).find(value => typeof value === 'string' && value);
    throw new Error(first || errorMessage(error));
  }
}
