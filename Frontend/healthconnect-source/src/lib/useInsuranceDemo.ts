import { useCallback, useEffect, useRef, useState } from 'react';
import { INSURANCE_CHANGED } from './insuranceDemo';
import { isDemoMode } from './demo';
import { loadInsurance, type InsuranceState } from './insuranceStore';

/** Insurance policies and claims: browser storage in demo mode, the backend otherwise. */
export function useInsuranceDemo() {
  const [state, setState] = useState<InsuranceState | null>(null);
  const [error, setError] = useState('');
  const latest = useRef(0);
  const refresh = useCallback(() => {
    const call = ++latest.current;
    loadInsurance()
      .then(next => { if (call === latest.current) { setState(next); setError(''); } })
      .catch(failure => { if (call === latest.current) { setState(null); setError(failure instanceof Error ? failure.message : 'Unable to load insurance.'); } });
  }, []);
  useEffect(() => {
    refresh();
    window.addEventListener(INSURANCE_CHANGED, refresh);
    window.addEventListener('focus', refresh);
    if (isDemoMode) window.addEventListener('storage', refresh);
    return () => {
      window.removeEventListener(INSURANCE_CHANGED, refresh);
      window.removeEventListener('storage', refresh);
      window.removeEventListener('focus', refresh);
    };
  }, [refresh]);
  return { state, error, refresh };
}
