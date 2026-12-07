import React, { useEffect, useState } from 'react';
import { useNfcDemoState } from '../../lib/useNfcDemoState';
import { revokeConsent, updateConsent, REGULAR_SCOPES } from '../../lib/nfcDemo';
import { grantLiveConsent, loadHospitalOptions, revokeLiveConsent, type HospitalOption } from '../../lib/liveNfc';
import { isDemoMode } from '../../lib/demo';
import { Button } from '../../components/common/Button';
import { Card } from '../../components/common/Card';

const inOneYear = () => { const end = new Date(); end.setFullYear(end.getFullYear() + 1); return end.toISOString().slice(0, 10); };
/** The backend allows consent to last at most one year from now. */
const latestLiveExpiry = () => { const end = new Date(); end.setDate(end.getDate() + 364); return end.toISOString().slice(0, 10); };
const fieldClass = 'block w-full mt-1 p-2.5 text-sm border border-slate-200 dark:border-slate-700 rounded-xl bg-white dark:bg-slate-900';

function GrantConsentForm({ onDone }: { onDone: (message: string) => void }) {
  const [hospitals, setHospitals] = useState<HospitalOption[] | null>(null);
  const [hospitalId, setHospitalId] = useState('');
  const [scopes, setScopes] = useState<string[]>(['Basic Profile', 'Medical Summary']);
  const [expiry, setExpiry] = useState(latestLiveExpiry());
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    loadHospitalOptions().then(list => { setHospitals(list); setHospitalId(list[0]?.id ?? ''); })
      .catch(e => setError((e as Error).message));
  }, []);
  const toggle = (scope: string) => setScopes(current => current.includes(scope) ? current.filter(s => s !== scope) : [...current, scope]);
  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); if (busy) return;
    setBusy(true); setError('');
    try { await grantLiveConsent({ hospitalId, scopes, expiresAt: expiry }); onDone('Access granted.'); }
    catch (e) { setError((e as Error).message); }
    finally { setBusy(false); }
  };
  return <Card className="p-5"><form className="space-y-4" onSubmit={submit}>
    <h2 className="font-bold">Grant access to a hospital</h2>
    {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
    <label className="block text-sm font-semibold">Hospital
      <select aria-label="Hospital" required className={fieldClass} value={hospitalId} onChange={e => setHospitalId(e.target.value)} disabled={!hospitals}>
        {!hospitals && <option>Loading hospitals...</option>}
        {hospitals?.map(h => <option key={h.id} value={h.id}>{h.name}{h.city ? ' · ' + h.city : ''}</option>)}
      </select>
    </label>
    <fieldset className="space-y-2"><legend className="text-sm font-semibold">What they can see</legend>
      {[...REGULAR_SCOPES].map(scope => <label key={scope} className="flex items-center gap-2 text-sm">
        <input type="checkbox" checked={scopes.includes(scope)} disabled={scope === 'Basic Profile'} onChange={() => toggle(scope)} />{scope}</label>)}
    </fieldset>
    <label className="block text-sm font-semibold">Access ends on
      <input type="date" required className={fieldClass} value={expiry} min={new Date().toISOString().slice(0, 10)} max={latestLiveExpiry()} onChange={e => setExpiry(e.target.value)} />
    </label>
    <Button type="submit" disabled={busy || !hospitalId}>{busy ? 'Saving...' : 'Grant Access'}</Button>
  </form></Card>;
}

export function ConsentManagementPage() {
  const { state, error, refresh } = useNfcDemoState();
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const [adding, setAdding] = useState(false);
  const run = async (fn: () => unknown, done: string) => {
    if (busy) return;
    setBusy(true);
    try { await fn(); setNotice(done); }
    catch (e) { setNotice((e as Error).message); }
    finally { setBusy(false); }
  };
  const regrant = (id: string, hospitalId: string, providerId: string, scopes: string[]) => isDemoMode
    ? run(() => updateConsent(id, [...REGULAR_SCOPES], inOneYear()), 'Consent updated. Previous provider access has been cleared.')
    : run(() => grantLiveConsent({ hospitalId, providerUserId: providerId, scopes: scopes.includes('Basic Profile') ? scopes : ['Basic Profile', ...scopes], expiresAt: latestLiveExpiry() }), 'Access granted again for one year.');
  if (error) return <p role="alert">{error}<Button onClick={refresh}>Retry</Button></p>;
  const consents = state?.consents ?? [];
  return <div className="max-w-4xl mx-auto space-y-5">
    <h1 className="text-2xl font-bold">Consent Management</h1>
    <p>{isDemoMode ? 'Manage access to your account’s simulated record summaries. Changes persist in this browser.'
      : 'Choose which hospitals and clinicians can see your records, and for how long.'}</p>
    {!isDemoMode && <Button variant="outline" onClick={() => setAdding(a => !a)}>{adding ? 'Close' : 'Grant New Access'}</Button>}
    {adding && <GrantConsentForm onDone={message => { setAdding(false); setNotice(message); }} />}
    {notice && <p role="status">{notice}</p>}
    {!state && <p role="status">Loading consent...</p>}
    {state && consents.length === 0 && <p>You haven't given any hospital access yet.</p>}
    {consents.map(c => <Card key={c.id} className="p-5 space-y-3">
      <h2 className="font-bold">{c.provider}</h2><p>{c.facility}</p>
      <p>{c.status === 'ACTIVE' && Date.parse(c.expiry) <= Date.now() ? 'EXPIRED' : c.status} · Expires {c.expiry}</p>
      <p>{c.scopes.join(', ')}</p>
      {c.status === 'ACTIVE'
        ? <Button disabled={busy} onClick={() => run(() => isDemoMode ? revokeConsent(c.id) : revokeLiveConsent(c.id), 'Consent revoked. Previous provider access has been cleared.')}>Revoke Access</Button>
        : <Button disabled={busy} onClick={() => regrant(c.id, c.hospitalId, c.providerId, c.scopes)}>{isDemoMode ? 'Grant demo summary access for one year' : 'Grant again for one year'}</Button>}
    </Card>)}
  </div>;
}
