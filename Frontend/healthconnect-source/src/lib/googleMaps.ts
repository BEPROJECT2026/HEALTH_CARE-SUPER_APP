// Google Maps helpers for the SOS screens.
// Without a key: map previews use Google's public embed URL and links use Google Maps URLs.
// With VITE_GOOGLE_MAPS_API_KEY: previews use the Maps Embed API, and a device location is
// turned into a street address with the Geocoding API.

export interface MapTarget {
  latitude?: number;
  longitude?: number;
  address?: string;
}

const apiKey = (): string => (import.meta.env?.VITE_GOOGLE_MAPS_API_KEY ?? '').trim();

export function hasCoordinates(target: MapTarget): boolean {
  return Number.isFinite(target.latitude) && Number.isFinite(target.longitude)
    && Math.abs(target.latitude!) <= 90 && Math.abs(target.longitude!) <= 180;
}

/** What Google Maps should search for: coordinates when known, otherwise the typed address. */
export function mapQuery(target: MapTarget): string | null {
  if (hasCoordinates(target)) return `${target.latitude!.toFixed(6)},${target.longitude!.toFixed(6)}`;
  const address = (target.address ?? '').trim();
  return address.length >= 3 ? address : null;
}

export function googleMapsEmbedUrl(target: MapTarget): string | null {
  const query = mapQuery(target);
  if (!query) return null;
  const key = apiKey();
  if (key) return `https://www.google.com/maps/embed/v1/place?key=${encodeURIComponent(key)}&q=${encodeURIComponent(query)}&zoom=16`;
  return `https://maps.google.com/maps?q=${encodeURIComponent(query)}&z=16&output=embed`;
}

export function googleMapsLink(target: MapTarget): string | null {
  const query = mapQuery(target);
  return query ? `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(query)}` : null;
}

export function coordinatesLabel(latitude: number, longitude: number): string {
  return `Device location near ${latitude.toFixed(5)}, ${longitude.toFixed(5)}`;
}

/** Street address for a device location, or null when no key is set or the lookup fails. */
export async function reverseGeocode(latitude: number, longitude: number): Promise<string | null> {
  const key = apiKey();
  if (!key) return null;
  try {
    const url = `https://maps.googleapis.com/maps/api/geocode/json?latlng=${latitude},${longitude}&key=${encodeURIComponent(key)}`;
    const response = await fetch(url);
    if (!response.ok) return null;
    const body = await response.json() as { status?: string; results?: { formatted_address?: string }[] };
    const address = body.status === 'OK' ? body.results?.[0]?.formatted_address : undefined;
    return address && address.trim().length >= 3 ? address.trim().slice(0, 500) : null;
  } catch {
    return null;
  }
}

export type LocationFailure = 'UNSUPPORTED' | 'DENIED' | 'TIMEOUT' | 'UNAVAILABLE';

export class DeviceLocationError extends Error {
  constructor(public readonly reason: LocationFailure) {
    super(reason);
  }
}

const request = (options: PositionOptions) => new Promise<GeolocationPosition>((resolve, reject) =>
  navigator.geolocation.getCurrentPosition(resolve, reject, options));

/**
 * Device position. Laptops without GPS often time out in high-accuracy mode,
 * so a timeout or "unavailable" retries once with normal accuracy.
 */
export async function getDevicePosition(): Promise<GeolocationPosition> {
  if (typeof navigator === 'undefined' || !navigator.geolocation || !window.isSecureContext) {
    throw new DeviceLocationError('UNSUPPORTED');
  }
  try {
    return await request({ enableHighAccuracy: true, timeout: 10000, maximumAge: 0 });
  } catch (first) {
    const code = (first as GeolocationPositionError)?.code;
    if (code === 1) throw new DeviceLocationError('DENIED');
    try {
      return await request({ enableHighAccuracy: false, timeout: 15000, maximumAge: 30000 });
    } catch (second) {
      const again = (second as GeolocationPositionError)?.code;
      throw new DeviceLocationError(again === 1 ? 'DENIED' : again === 3 ? 'TIMEOUT' : 'UNAVAILABLE');
    }
  }
}

export function locationFailureMessage(reason: LocationFailure): string {
  switch (reason) {
    case 'UNSUPPORTED':
      return 'Device location is unavailable in this browser. Open the app on https or localhost, or enter an address below.';
    case 'DENIED':
      return 'Location permission denied. Allow location for this site in the browser (lock icon in the address bar). On a Mac, also turn on Location Services for your browser in System Settings > Privacy & Security. Or enter an address below.';
    case 'TIMEOUT':
      return 'Device location timed out. Move near a window or turn on Wi-Fi, then try again, or enter an address below.';
    default:
      return 'Device location is unavailable right now. Enter an address or landmark below.';
  }
}
