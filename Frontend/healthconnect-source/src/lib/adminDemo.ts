import { demoStorageKey, readStored, writeStored } from './demo';
import type { AdminUser, FacilityDraft, FacilitySummary, PendingHospital } from './adminRules';

/** Demo-only admin data, kept in this browser. Every sample name ends in "(Sample)". */
interface AdminDemoState {
  users: AdminUser[];
  hospitals: PendingHospital[];
  facilities: FacilitySummary[];
}

const KEY = 'hc_admin_demo';

function seed(): AdminDemoState {
  return {
    users: [
      { id: 'u-101', email: 'dr.mehta@example.test', fullName: 'Dr. Kavya Mehta (Sample)', role: 'PATIENT', active: true },
      { id: 'u-102', email: 'frontdesk@sunrise.example.test', fullName: 'Sunrise Front Desk (Sample)', role: 'HOSPITAL', active: true },
      { id: 'u-103', email: 'rohan.patil@example.test', fullName: 'Rohan Patil (Sample)', role: 'PATIENT', active: false },
    ],
    hospitals: [
      { id: 'h-201', name: 'Sunrise Multispeciality Hospital (Sample)', registrationNumber: 'MH-PUN-0451', address: 'Baner Road', city: 'Pune', state: 'Maharashtra', phone: '+91 20 5550 0451', verified: false, active: true, createdAt: '2026-12-02T09:30:00Z' },
      { id: 'h-202', name: 'Lotus Children\'s Clinic (Sample)', registrationNumber: 'MH-PUN-0778', address: 'Aundh', city: 'Pune', state: 'Maharashtra', phone: '+91 20 5550 0778', verified: false, active: true, createdAt: '2026-12-04T14:10:00Z' },
    ],
    facilities: [
      { id: 'p-301', type: 'PHARMACY', name: 'CityCare Pharmacy (Sample)', verified: true, active: true },
      { id: 'b-401', type: 'BLOOD_BANK', name: 'Pune Blood Centre (Sample)', verified: false, active: true },
    ],
  };
}

function key(): string {
  return demoStorageKey(KEY);
}

export function readAdminDemo(): AdminDemoState {
  return readStored<AdminDemoState>(key(), seed());
}

function save(state: AdminDemoState): AdminDemoState {
  writeStored(key(), state);
  return state;
}

export function demoFindUsers(email: string): AdminUser[] {
  const q = email.trim().toLowerCase();
  return readAdminDemo().users.filter(user => user.email.toLowerCase() === q);
}

export function demoUpdateUser(id: string, changes: Partial<Pick<AdminUser, 'role' | 'active'>>): AdminUser {
  const state = readAdminDemo();
  const user = state.users.find(item => item.id === id);
  if (!user) throw new Error('User not found.');
  Object.assign(user, changes);
  save(state);
  return { ...user };
}

export function demoPendingHospitals(): PendingHospital[] {
  return readAdminDemo().hospitals.filter(hospital => !hospital.verified && hospital.active);
}

export function demoSetHospital(id: string, changes: Partial<Pick<PendingHospital, 'verified' | 'active'>>): PendingHospital {
  const state = readAdminDemo();
  const hospital = state.hospitals.find(item => item.id === id);
  if (!hospital) throw new Error('Hospital not found.');
  Object.assign(hospital, changes);
  save(state);
  return { ...hospital };
}

export function demoFacilities(): FacilitySummary[] {
  return readAdminDemo().facilities;
}

export function demoCreateFacility(draft: FacilityDraft): FacilitySummary {
  const state = readAdminDemo();
  const facility: FacilitySummary = {
    id: (draft.kind === 'PHARMACY' ? 'p-' : 'b-') + Date.now().toString(36),
    type: draft.kind, name: draft.name.trim(), verified: false, active: true,
  };
  state.facilities = [facility, ...state.facilities];
  save(state);
  return facility;
}
