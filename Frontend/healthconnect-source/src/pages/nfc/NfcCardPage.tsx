import React, { useState } from 'react';
import { useNfcDemoState } from '../../lib/useNfcDemoState';
import { issueCredential, revokeCredential, maskedCredential } from '../../lib/nfcDemo';
import { issueLiveCredential, revokeLiveCredential } from '../../lib/liveNfc';
import { isDemoMode } from '../../lib/demo';
import { Button } from '../../components/common/Button';
import { Card } from '../../components/common/Card';

const shortId = (id: string) => isDemoMode ? maskedCredential(id) : 'Card ' + id.slice(0, 8).toUpperCase();

export function NfcCardPage() {
  const { state, error, refresh } = useNfcDemoState();
  const [notice, setNotice] = useState('');
  const [token, setToken] = useState('');
  const [busy, setBusy] = useState(false);
  const run = async (action: () => unknown, done: string) => {
    if (busy) return;
    setBusy(true); setNotice('');
    try { await action(); setNotice(done); }
    catch (e) { setNotice((e as Error).message); }
    finally { setBusy(false); }
  };
  const issue = () => run(async () => {
    if (isDemoMode) { issueCredential(); return; }
    const issued = await issueLiveCredential();
    setToken(issued.token ?? '');
  }, isDemoMode ? 'Demo card updated in this browser.' : 'New card issued. Any earlier card has been revoked.');
  const revoke = (id: string) => run(() => isDemoMode ? revokeCredential(id) : revokeLiveCredential(id),
    isDemoMode ? 'Demo card updated in this browser.' : 'Card revoked. Providers can no longer use it.');

  if (error) return <p role="alert">{error}<Button onClick={refresh}>Retry</Button></p>;
  if (!state) return <p role="status">Loading card...</p>;
  const card = state.credentials[0];
  const status = card ? (card.expiresAt && Date.parse(card.expiresAt) <= Date.now() ? 'EXPIRED' : card.status) : '';
  return <div className="max-w-3xl mx-auto space-y-5">
    <h1 className="text-2xl font-bold">My NFC card</h1>
    <p>{isDemoMode ? 'Demo identifier only. No physical card is written. Copy the payload for the provider demo scanner.'
      : 'Your card lets a provider you have given consent to open your summary by scanning it.'}</p>
    {token && <Card className="p-5 space-y-3 border-amber-300">
      <h2 className="font-bold">Write this token to your card now</h2>
      <p className="text-sm">It is shown only once. If you lose it, request a replacement card.</p>
      <input aria-label="New card token" readOnly value={token} className="block w-full p-3 border rounded-lg bg-transparent font-mono text-sm" />
      <Button variant="outline" onClick={() => { navigator.clipboard?.writeText(token); setNotice('Token copied.'); }}>Copy token</Button>
    </Card>}
    {!card ? <Card className="p-6 space-y-4"><p>You don't have an NFC card yet.</p><Button disabled={busy} onClick={issue}>Issue NFC Card</Button></Card> :
    <Card className="p-6 space-y-4">
      <h2 className="font-bold">{shortId(card.id)}</h2>
      <p>Status: {status}</p>
      {card.expiresAt && <p>Expires: {new Date(card.expiresAt).toLocaleDateString()}</p>}
      {card.lastUsedAt && <p>Last used: {new Date(card.lastUsedAt).toLocaleString()}</p>}
      {isDemoMode && <label className="block">Demo scan payload<input aria-label="Demo scan payload" readOnly value={card.id} className="block w-full p-3 border rounded-lg bg-transparent" /></label>}
      <div className="flex flex-wrap gap-3">
        <Button disabled={busy || card.status !== 'ACTIVE'} onClick={() => revoke(card.id)}>Revoke Card</Button>
        <Button disabled={busy} onClick={issue}>{card.status === 'ACTIVE' ? 'Request Replacement' : 'Issue New Card'}</Button>
      </div>
      <p className="text-sm">Replacement revokes the previous card and any current access.</p>
    </Card>}
    {notice && <p role="status">{notice}</p>}
    {!isDemoMode && state.history.length > 0 && <Card className="p-5 space-y-2"><h2 className="font-bold">Recent scans</h2>
      <ul className="text-sm space-y-1">{state.history.slice(0, 10).map(h => <li key={h.id}>{new Date(h.timestamp).toLocaleString()} · {h.accessType} · {h.outcome}{h.reason ? ' · ' + h.reason : ''}</li>)}</ul></Card>}
  </div>;
}
