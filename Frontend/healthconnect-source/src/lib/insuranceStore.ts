import { apiClient } from '../api/axios';
import { isDemoMode } from './demo';
import { liveCall } from './liveApi';
import * as demo from './insuranceDemo';
import { INSURANCE_CHANGED } from './insuranceDemo';
import type { InsurancePolicy, InsuranceClaim, PolicyInput, ClaimInput, ClaimStatus, InsuranceDocument } from './insuranceRules';
import type { DocumentKind } from './insuranceDemo';

/**
 * Insurance actions used by the pages. Demo mode keeps everything in this browser;
 * otherwise every call goes to the backend's /api/v1/insurance endpoints.
 */
export interface InsuranceState { version: 1; policies: InsurancePolicy[]; claims: InsuranceClaim[]; }
type Num = number | string | null | undefined;
const num = (v: Num) => v === null || v === undefined ? 0 : Number(v);
const changed = () => window.dispatchEvent(new Event(INSURANCE_CHANGED));

interface PolicyDto { id: string; ownerId: string; provider: string; plan: string; policyNumber: string; memberId: string; coverage: Num;
  currency: string; status: string; declaredStatus?: string; startDate: string; endDate: string;
  coverages?: InsurancePolicy['coverages']; documents?: InsuranceDocument[]; createdAt: string; }
interface ClaimDto { id: string; ownerId: string; policyId: string; hospital: string; amount: Num; approvedAmount: Num; date: string;
  status: string; type: string; description: string; rejectionReason?: string; documents?: InsuranceDocument[];
  history?: { status: string; at: string; note?: string }[]; createdAt: string; }

const toPolicy = (p: PolicyDto): InsurancePolicy => ({
  id: p.id, ownerId: p.ownerId, provider: p.provider, plan: p.plan, policyNumber: p.policyNumber, memberId: p.memberId,
  coverage: num(p.coverage), currency: p.currency as InsurancePolicy['currency'],
  status: (p.declaredStatus ?? p.status) as InsurancePolicy['status'], startDate: p.startDate, endDate: p.endDate,
  coverages: (p.coverages ?? []).map(c => ({ name: c.name, limit: c.limit ?? '', description: c.description ?? '' })),
  documents: p.documents ?? [], createdAt: p.createdAt,
});
const toClaim = (c: ClaimDto): InsuranceClaim => ({
  id: c.id, ownerId: c.ownerId, policyId: c.policyId, hospital: c.hospital, amount: num(c.amount), approvedAmount: num(c.approvedAmount),
  date: c.date, status: c.status as ClaimStatus, type: c.type as InsuranceClaim['type'], description: c.description,
  rejectionReason: c.rejectionReason ?? '', documents: c.documents ?? [],
  history: (c.history ?? []).map(e => ({ status: e.status as ClaimStatus, at: e.at, note: e.note ?? '' })), createdAt: c.createdAt,
});

export async function loadInsurance(): Promise<InsuranceState> {
  if (isDemoMode) return demo.getInsuranceState();
  const [policies, claims] = await Promise.all([
    liveCall<PolicyDto[]>(() => apiClient.get('/api/v1/insurance/policies')),
    liveCall<ClaimDto[]>(() => apiClient.get('/api/v1/insurance/claims')),
  ]);
  return { version: 1, policies: policies.map(toPolicy), claims: claims.map(toClaim) };
}

/** Full (unmasked) identifiers for editing a policy. */
export async function policyIdentifiers(policy: InsurancePolicy): Promise<{ policyNumber: string; memberId: string }> {
  if (isDemoMode) return { policyNumber: policy.policyNumber, memberId: policy.memberId };
  const ids = await liveCall<Record<string, string>>(() => apiClient.get(`/api/v1/insurance/policies/${policy.id}/identifiers`));
  return { policyNumber: ids.policyNumber ?? '', memberId: ids.memberId ?? '' };
}

export async function savePolicy(input: PolicyInput, id?: string): Promise<InsurancePolicy> {
  if (isDemoMode) return demo.savePolicy(input, id);
  const body = { ...input, coverageNotes: input.coverageNotes ?? undefined };
  const saved = await liveCall<PolicyDto>(() => id ? apiClient.put(`/api/v1/insurance/policies/${id}`, body) : apiClient.post('/api/v1/insurance/policies', body));
  changed();
  return toPolicy(saved);
}
export async function deletePolicy(id: string) {
  if (isDemoMode) { await demo.deletePolicy(id); return; }
  await liveCall(() => apiClient.delete(`/api/v1/insurance/policies/${id}`));
  changed();
}
export async function saveClaim(input: ClaimInput, id?: string): Promise<InsuranceClaim> {
  if (isDemoMode) return demo.saveClaim(input, id);
  const saved = await liveCall<ClaimDto>(() => id ? apiClient.put(`/api/v1/insurance/claims/${id}`, input) : apiClient.post('/api/v1/insurance/claims', input));
  changed();
  return toClaim(saved);
}
/** Patients can only submit. Review decisions are made by an admin in live mode. */
export async function transitionClaim(id: string, status: ClaimStatus, amount?: number, reason = ''): Promise<InsuranceClaim> {
  if (isDemoMode) return demo.transitionClaim(id, status, amount, reason);
  if (status !== 'SUBMITTED') throw new Error('Claim decisions are made by the review team.');
  const saved = await liveCall<ClaimDto>(() => apiClient.post(`/api/v1/insurance/claims/${id}/submit`));
  changed();
  return toClaim(saved);
}
export async function deleteDraftClaim(id: string) {
  if (isDemoMode) { await demo.deleteDraftClaim(id); return; }
  await liveCall(() => apiClient.delete(`/api/v1/insurance/claims/${id}`));
  changed();
}
export async function uploadInsuranceDocument(kind: DocumentKind, id: string, file: File) {
  if (isDemoMode) return demo.uploadInsuranceDocument(kind, id, file);
  const form = new FormData();
  form.append('file', file);
  const saved = await liveCall<InsuranceDocument>(() => apiClient.post(`/api/v1/insurance/${kind === 'policy' ? 'policies' : 'claims'}/${id}/documents`, form,
    { headers: { 'Content-Type': 'multipart/form-data' } }));
  changed();
  return saved;
}
export async function readInsuranceDocument(kind: DocumentKind, id: string, documentId: string, documents: InsuranceDocument[]) {
  if (isDemoMode) return demo.readInsuranceDocument(kind, id, documentId);
  const document = documents.find(item => item.id === documentId);
  if (!document) throw new Error('Document not found.');
  try {
    const response = await apiClient.get(`/api/v1/insurance/documents/${documentId}`, { responseType: 'blob' });
    return { document, blob: response.data as Blob };
  } catch { throw new Error('The document could not be downloaded. Try again.'); }
}
export async function removeInsuranceDocument(kind: DocumentKind, id: string, documentId: string) {
  if (isDemoMode) { await demo.removeInsuranceDocument(kind, id, documentId); return; }
  await liveCall(() => apiClient.delete(`/api/v1/insurance/documents/${documentId}`));
  changed();
}
