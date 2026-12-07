import { useCallback, useEffect, useRef, useState } from 'react';
import { getNfcState, NFC_CHANGED } from './nfcDemo';
import { isDemoMode } from './demo';
import { loadLiveNfcState } from './liveNfc';

/** NFC card and consent state: browser storage in demo mode, the backend otherwise. */
export function useNfcDemoState() {
  const [state, setState] = useState<ReturnType<typeof getNfcState> | null>(null);
  const [error, setError] = useState('');
  const latest = useRef(0);
  const refresh = useCallback(() => {
    if (isDemoMode) {
      try { setState(getNfcState()); setError(''); }
      catch (failure) { setState(null); setError(failure instanceof Error ? failure.message : 'Unable to load NFC demo data.'); }
      return;
    }
    const call = ++latest.current;
    loadLiveNfcState()
      .then(next => { if (call === latest.current) { setState(next); setError(''); } })
      .catch(failure => { if (call === latest.current) { setState(null); setError(failure instanceof Error ? failure.message : 'Unable to load NFC data.'); } });
  }, []);
  useEffect(() => {
    refresh();
    window.addEventListener(NFC_CHANGED, refresh);
    if (isDemoMode) window.addEventListener('storage', refresh);
    return () => {
      window.removeEventListener(NFC_CHANGED, refresh);
      window.removeEventListener('storage', refresh);
    };
  }, [refresh]);
  return { state, error, refresh };
}
