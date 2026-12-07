import type { UserRole } from '../types';

/** Roles an administrator can assign; matches AdminDtos.RoleRequest on the backend. */
export const ASSIGNABLE_ROLES: UserRole[] = [
  'PATIENT', 'DOCTOR', 'HOSPITAL', 'PHARMACY', 'DIAGNOSTIC_CENTER', 'AMBULANCE_PROVIDER', 'BLOOD_BANK', 'ADMIN',
];

export interface AdminUser {
  id: string;
  email: string;
  fullName: string;
  role: UserRole;
  active: boolean;
}

export interface PendingHospital {
  id: string;
  name: string;
  registrationNumber?: string;
  address?: string;
  city?: string;
  state?: string;
  phone?: string;
  verified: boolean;
  active: boolean;
  createdAt?: string;
}

export interface FacilitySummary {
  id: string;
  type: string;
  name: string;
  verified: boolean;
  active: boolean;
}

export type FacilityKind = 'PHARMACY' | 'BLOOD_BANK';

export interface FacilityDraft {
  kind: FacilityKind;
  name: string;
  address: string;
  city: string;
  phone: string;
  licenseNumber: string;
  open24x7: boolean;
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** The backend looks users up by exact email (case-insensitive). */
export function validateEmailQuery(raw: string): string | null {
  const email = raw.trim();
  if (!email) return 'Enter the email address the person signed in with.';
  if (!EMAIL.test(email)) return 'Enter a complete email address, for example doctor@clinic.in.';
  return null;
}

/** Mirrors AdminService: administrators cannot change their own role or disable themselves. */
export function validateRoleChange(actorEmail: string | undefined, target: AdminUser, role: string): string | null {
  if (!ASSIGNABLE_ROLES.includes(role as UserRole)) return 'Choose a valid role.';
  if (actorEmail && target.email.toLowerCase() === actorEmail.toLowerCase()) return 'You cannot change your own role.';
  if (target.role === role) return 'This person already has that role.';
  return null;
}

export function validateStatusChange(actorEmail: string | undefined, target: AdminUser, active: boolean): string | null {
  if (actorEmail && target.email.toLowerCase() === actorEmail.toLowerCase() && !active) return 'You cannot disable your own account.';
  if (target.active === active) return active ? 'This account is already active.' : 'This account is already disabled.';
  return null;
}

export function validateFacility(draft: FacilityDraft): string | null {
  if (draft.name.trim().length < 3) return 'Enter the facility name.';
  if (draft.name.trim().length > 255) return 'The facility name is too long.';
  if (draft.address.trim().length < 5) return 'Enter the full address.';
  if (draft.address.trim().length > 500) return 'The address is too long.';
  if (draft.phone && !/^[+\d][\d\s-]{6,19}$/.test(draft.phone.trim())) return 'Enter a valid phone number.';
  return null;
}

export function facilityPayload(draft: FacilityDraft): Record<string, unknown> {
  const base = { name: draft.name.trim(), address: draft.address.trim(), city: draft.city.trim() || undefined };
  if (draft.kind === 'PHARMACY') {
    return { ...base, phone: draft.phone.trim() || undefined, licenseNumber: draft.licenseNumber.trim() || undefined };
  }
  return { ...base, contactNumber: draft.phone.trim() || undefined, open24x7: draft.open24x7 };
}

export function roleLabel(role: string): string {
  return role.split('_').map(word => word.charAt(0) + word.slice(1).toLowerCase()).join(' ');
}
