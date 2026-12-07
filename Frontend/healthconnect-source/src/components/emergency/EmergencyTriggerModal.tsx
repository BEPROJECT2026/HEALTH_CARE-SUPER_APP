import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { MapPin, Siren } from 'lucide-react';
import { Modal } from '../common/Modal';
import { Button } from '../common/Button';
import { LocationMap } from './LocationMap';
import { useEmergencyStore } from '../../stores/emergencyStore';
import { emergencyTypes, validateSos, type SosInput } from '../../lib/emergencyRules';
import { isDemoMode } from '../../lib/demo';
import { coordinatesLabel, DeviceLocationError, getDevicePosition, locationFailureMessage, reverseGeocode } from '../../lib/googleMaps';

// The backend refuses a device location older than 120 s; refresh it before sending if it is close to that.
const REFRESH_AFTER_MS = 90_000;

export function EmergencyTriggerModal() {
  const { isTriggerModalOpen, setIsTriggerModalOpen, triggerSOS, isActive, busy, error } = useEmergencyStore();
  const [input, setInput] = useState<SosInput>({ clientRequestId: '', emergencyType: emergencyTypes[0], address: '', locationSource: 'MANUAL' });
  const [locating, setLocating] = useState(false);
  const [locationMessage, setLocationMessage] = useState('');
  const [formError, setFormError] = useState('');
  const [previewAddress, setPreviewAddress] = useState('');
  const autoAddress = useRef('');
  const inputRef = useRef(input);
  inputRef.current = input;
  const attempt = useRef(0);
  const navigate = useNavigate();

  useEffect(() => {
    attempt.current++;
    setLocating(false);
    setLocationMessage('');
    setFormError('');
    setPreviewAddress('');
    autoAddress.current = '';
    if (isTriggerModalOpen) setInput({ clientRequestId: crypto.randomUUID(), emergencyType: emergencyTypes[0], address: '', locationSource: 'MANUAL' });
    return () => { attempt.current++; };
  }, [isTriggerModalOpen]);

  // Show the typed address on Google Maps once the person stops typing.
  useEffect(() => {
    if (input.locationSource !== 'MANUAL') return;
    const text = input.address.trim();
    const timer = window.setTimeout(() => setPreviewAddress(text.length >= 10 ? text : ''), 700);
    return () => window.clearTimeout(timer);
  }, [input.address, input.locationSource]);

  const capture = async (token: number): Promise<SosInput | null> => {
    const position = await getDevicePosition();
    if (token !== attempt.current) return null;
    const { latitude, longitude, accuracy } = position.coords;
    const fallback = coordinatesLabel(latitude, longitude);
    const current = inputRef.current;
    // Fill the address box only if it is empty or still holds the text filled in last time.
    const keepTyped = Boolean(current.address.trim()) && current.address !== autoAddress.current;
    if (!keepTyped) autoAddress.current = fallback;
    const next: SosInput = { ...current, latitude, longitude, accuracyMeters: accuracy, locationCapturedAt: new Date(position.timestamp).toISOString(), locationSource: 'GPS', address: keepTyped ? current.address : fallback };
    inputRef.current = next;
    setInput(next);
    reverseGeocode(latitude, longitude).then(street => {
      if (!street || token !== attempt.current) return;
      setInput(current => {
        if (current.address !== autoAddress.current) return current;
        autoAddress.current = street;
        return { ...current, address: street };
      });
    });
    return next;
  };

  const locate = async () => {
    const token = ++attempt.current;
    setLocating(true);
    setFormError('');
    setLocationMessage('Finding your device location...');
    try {
      await capture(token);
      if (token !== attempt.current) return;
      setLocationMessage('Device location captured. Check the pin on the map and add a landmark if you can.');
    } catch (failure) {
      if (token !== attempt.current) return;
      setLocationMessage(locationFailureMessage(failure instanceof DeviceLocationError ? failure.reason : 'UNAVAILABLE'));
    } finally {
      if (token === attempt.current) setLocating(false);
    }
  };

  const manual = () => {
    attempt.current++;
    setLocating(false);
    setInput(current => ({
      ...current, locationSource: 'MANUAL', latitude: undefined, longitude: undefined, accuracyMeters: undefined, locationCapturedAt: undefined,
      address: current.address === autoAddress.current ? '' : current.address,
    }));
    autoAddress.current = '';
    setLocationMessage('Type the full address or a landmark. The map below shows what Google Maps finds, so you can check it before sending.');
  };

  const confirm = async () => {
    if (isActive) { setIsTriggerModalOpen(false); navigate('/app/emergency'); return; }
    let toSend = input;
    const capturedAt = Date.parse(input.locationCapturedAt ?? '');
    if (input.locationSource === 'GPS' && (!Number.isFinite(capturedAt) || Date.now() - capturedAt > REFRESH_AFTER_MS)) {
      const token = ++attempt.current;
      setLocating(true);
      setLocationMessage('Refreshing device location before sending...');
      try {
        const fresh = await capture(token);
        if (!fresh) return;
        toSend = fresh;
      } catch (failure) {
        setLocationMessage(locationFailureMessage(failure instanceof DeviceLocationError ? failure.reason : 'UNAVAILABLE'));
        setFormError('Could not refresh the device location. Try again or use a manual location.');
        return;
      } finally {
        if (token === attempt.current) setLocating(false);
      }
    }
    const invalid = validateSos(toSend);
    setFormError(invalid ?? '');
    if (!invalid && await triggerSOS(toSend)) navigate('/app/emergency');
  };

  const showGpsMap = input.locationSource === 'GPS' && input.latitude !== undefined && input.longitude !== undefined;

  return <Modal isOpen={isTriggerModalOpen} onClose={() => { if (!busy) setIsTriggerModalOpen(false); }} title={isDemoMode ? 'Create a demo SOS request' : 'Confirm emergency request'} maxWidth="md">
    <div className="space-y-4">
      <div className="p-4 rounded-xl bg-rose-50 text-rose-900 dark:bg-rose-950 dark:text-rose-200 text-sm space-y-2">
        <p className="font-bold">{isDemoMode ? 'Demo only - no emergency services are contacted.' : 'A request does not confirm ambulance dispatch.'}</p>
        <a href="tel:112" className="font-bold underline">Call 112 in India for emergency assistance</a>
      </div>
      {isActive ? <p>A request is already active for your account. Open it to view the saved status.</p> : <>
        <label className="block text-sm font-semibold">Emergency type
          <select className="block w-full rounded-lg border p-3 mt-2 dark:bg-slate-900" value={input.emergencyType} onChange={e => setInput(current => ({ ...current, emergencyType: e.target.value }))}>
            {emergencyTypes.map(type => <option key={type}>{type}</option>)}
          </select>
        </label>
        <div className="flex flex-wrap gap-2">
          <Button variant={input.locationSource === 'GPS' ? 'primary' : 'outline'} onClick={locate} isLoading={locating} disabled={busy} leftIcon={<MapPin className="w-4 h-4" />}>Use device location</Button>
          <Button variant={input.locationSource === 'MANUAL' ? 'primary' : 'ghost'} onClick={manual} disabled={busy}>Use manual location</Button>
        </div>
        {locationMessage && <p role="status" className="text-sm text-slate-500">{locationMessage}</p>}
        {showGpsMap && <>
          <p className="text-xs font-mono">{input.latitude!.toFixed(5)}, {input.longitude!.toFixed(5)} · accuracy about {Math.round(input.accuracyMeters ?? 0)} m</p>
          <LocationMap latitude={input.latitude} longitude={input.longitude} label="Your device location" />
        </>}
        <label htmlFor="sos-address" className="block text-sm font-semibold">Location or landmark</label>
        <textarea id="sos-address" className="block w-full rounded-lg border p-3 mt-2 dark:bg-slate-900" rows={3} maxLength={500} value={input.address} onChange={e => setInput(current => ({ ...current, address: e.target.value }))} placeholder="Building, street, area and city" />
        {input.locationSource === 'GPS' && <p className="text-xs text-slate-500">Filled from your device location. Add a flat number or landmark so responders can find you.</p>}
        {input.locationSource === 'MANUAL' && previewAddress && <LocationMap address={previewAddress} label="Typed address on Google Maps" />}
        <p className="text-xs text-slate-500">Location is saved only when you confirm. Your saved emergency contact is not automatically notified.</p>
      </>}
      {(formError || error) && <p role="alert" className="text-sm text-rose-700 dark:text-rose-300">{formError || error}</p>}
      <div className="flex flex-wrap gap-3">
        <Button variant="outline" disabled={busy} onClick={() => setIsTriggerModalOpen(false)}>Close</Button>
        <Button variant="danger" isLoading={busy} disabled={locating} onClick={confirm} leftIcon={<Siren className="w-4 h-4" />}>{isActive ? 'View active request' : isDemoMode ? 'Confirm demo SOS' : 'Confirm SOS request'}</Button>
      </div>
    </div>
  </Modal>;
}
