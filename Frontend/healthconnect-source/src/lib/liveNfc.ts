import { apiClient } from '../api/axios';
import { liveCall } from './liveApi';
import { NFC_CHANGED } from './nfcDemo';
import type { DemoCredential, DemoConsent, DemoAudit } from './nfcDemo';

/** Live (backend) versions of the NFC card and consent actions used by the patient pages. */
interface CredentialDto {
  id: string; status: string; issuedAt: string; expiresAt?: string; lastUsedAt?: string; token?: string; label?: string;
}
interface ConsentDto {
  id: string; hospitalId: string; providerUserId?: string; providerName?: string; provider?: string; facility?: string;
  scopes?: string[]; accessScope?: string[]; dateGranted?: string; grantedAt?: string; expiry?: string; expiresAt?: string; status: string;
}
interface AccessLogDto { id: string; accessType: string; granted: boolean; reason?: string; denialCode?: string; timestamp: string; }
export interface HospitalOption { id: string; name: string; city?: string; }
export interface LiveNfcState {
  version: 1; credentials: DemoCredential[]; consents: DemoConsent[]; history: DemoAudit[]; revision: number;
}

const changed = () => window.dispatchEvent(new Event(NFC_CHANGED));
const toCredential = (c: CredentialDto): DemoCredential => ({
  id: c.id, patientId: '', status: (['ACTIVE', 'REVOKED', 'EXPIRED'].includes(c.status) ? c.status : 'REVOKED') as DemoCredential['status'],
  issuedAt: c.issuedAt, expiresAt: c.expiresAt ?? '', lastUsedAt: c.lastUsedAt ?? null,
});
const toConsent = (c: ConsentDto): DemoConsent => ({
  id: c.id, providerId: c.providerUserId ?? '', hospitalId: c.hospitalId,
  provider: c.providerName ?? c.provider ?? 'Any clinician at this facility', facility: c.facility ?? '',
  scopes: c.scopes ?? c.accessScope ?? [], dateGranted: (c.dateGranted ?? c.grantedAt ?? '').slice(0, 10),
  expiry: (c.expiry ?? c.expiresAt ?? '').slice(0, 10),
  status: (['ACTIVE', 'EXPIRED', 'REVOKED'].includes(c.status) ? c.status : 'EXPIRED') as DemoConsent['status'],
});

export async function loadLiveNfcState(): Promise<LiveNfcState> {
  const [credentials, consents, log] = await Promise.all([
    liveCall<CredentialDto[]>(() => apiClient.get('/api/v1/nfc/credentials')),
    liveCall<ConsentDto[]>(() => apiClient.get('/api/v1/consents')),
    liveCall<AccessLogDto[]>(() => apiClient.get('/api/v1/nfc/access-log')).catch(() => [] as AccessLogDto[]),
  ]);
  const sorted = [...credentials].sort((a, b) => (a.status === 'ACTIVE' ? -1 : 0) - (b.status === 'ACTIVE' ? -1 : 0) || b.issuedAt.localeCompare(a.issuedAt));
  return {
    version: 1, revision: 0, credentials: sorted.map(toCredential), consents: consents.map(toConsent),
    history: log.map(entry => ({ id: entry.id, timestamp: entry.timestamp, accessType: entry.accessType === 'EMERGENCY' ? 'EMERGENCY' : 'STANDARD',
      outcome: entry.granted ? 'GRANTED' : 'DENIED', reason: entry.reason ?? entry.denialCode ?? '', scopes: [] })),
  };
}

/** Issues a card. The returned token is shown once and must be written to the card. */
export async function issueLiveCredential(): Promise<{ id: string; token?: string }> {
  const card = await liveCall<CredentialDto>(() => apiClient.post('/api/v1/nfc/credentials', {}));
  changed();
  return { id: card.id, token: card.token };
}
export async function revokeLiveCredential(id: string) {
  await liveCall(() => apiClient.post(`/api/v1/nfc/credentials/${encodeURIComponent(id)}/revoke`));
  changed();
}
export async function revokeLiveConsent(id: string) {
  await liveCall(() => apiClient.post(`/api/v1/consents/${encodeURIComponent(id)}/revoke`));
  changed();
}
export async function grantLiveConsent(input: { hospitalId: string; providerUserId?: string; scopes: string[]; expiresAt: string; purpose?: string }) {
  if (!input.scopes.includes('Basic Profile')) throw new Error('Include Basic Profile when granting access.');
  await liveCall(() => apiClient.post('/api/v1/consents', { ...input, providerUserId: input.providerUserId || undefined }));
  changed();
}
export async function loadHospitalOptions(): Promise<HospitalOption[]> {
  const hospitals = await liveCall<HospitalOption[]>(() => apiClient.get('/api/v1/hospitals'));
  return hospitals.map(h => ({ id: h.id, name: h.name, city: h.city }));
}
