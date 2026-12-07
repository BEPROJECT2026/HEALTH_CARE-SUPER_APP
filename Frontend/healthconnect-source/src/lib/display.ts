/**
 * The live backend sends null for values it has no source for (distance, rating,
 * discount, bed counts). These helpers keep the UI from crashing or printing "null".
 */
export const isNum = (value: unknown): value is number =>
  typeof value === 'number' && Number.isFinite(value);

export function money(amount: number | null | undefined, currency?: string | null): string {
  if (!isNum(amount)) return '—';
  if (currency && currency !== 'USD') {
    try {
      return new Intl.NumberFormat('en-IN', { style: 'currency', currency }).format(amount);
    } catch { /* unknown currency code: fall through */ }
  }
  return '$' + amount.toFixed(2);
}

export function hasDiscount(price: number | null | undefined, discount: number | null | undefined): discount is number {
  return isNum(price) && isNum(discount) && discount < price;
}

export const distanceLabel = (km: number | null | undefined) =>
  isNum(km) ? `${km} km away` : 'Distance unavailable';

export const ratingLabel = (rating: number | null | undefined) =>
  isNum(rating) ? String(rating) : 'New';

/** Sort helper: known numbers ascending, nulls last. */
export const compareNullableAsc = (a: number | null | undefined, b: number | null | undefined) =>
  isNum(a) && isNum(b) ? a - b : isNum(a) ? -1 : isNum(b) ? 1 : 0;

/** Sort helper: known numbers descending, nulls last. */
export const compareNullableDesc = (a: number | null | undefined, b: number | null | undefined) =>
  isNum(a) && isNum(b) ? b - a : isNum(a) ? -1 : isNum(b) ? 1 : 0;
