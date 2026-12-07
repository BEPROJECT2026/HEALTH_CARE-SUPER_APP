import test from 'node:test';
import assert from 'node:assert/strict';
import {
  facilityPayload, roleLabel, validateEmailQuery, validateFacility, validateRoleChange, validateStatusChange,
  type AdminUser, type FacilityDraft,
} from './adminRules';
import { demoCreateFacility, demoFindUsers, demoPendingHospitals, demoSetHospital, demoUpdateUser, readAdminDemo } from './adminDemo';
import { demoUser, saveDemoSession } from './demo';

const doctor: AdminUser = { id: 'u-1', email: 'doc@clinic.in', fullName: 'Doc', role: 'PATIENT', active: true };
const draft: FacilityDraft = { kind: 'PHARMACY', name: 'Care Pharmacy', address: '12 FC Road', city: 'Pune', phone: '+91 20 5550 1234', licenseNumber: 'DL-1', open24x7: false };

function storage() {
  const entries = new Map<string, string>();
  return { getItem: (key: string) => entries.get(key) ?? null, setItem: (key: string, value: string) => { entries.set(key, value); }, removeItem: (key: string) => { entries.delete(key); } };
}
function setup() {
  Object.defineProperty(globalThis, 'localStorage', { value: storage(), configurable: true });
  Object.defineProperty(globalThis, 'sessionStorage', { value: storage(), configurable: true });
  saveDemoSession({ ...demoUser('admin.rules@example.test'), role: 'ADMIN' });
}

test('user lookup needs a complete email, like the backend', () => {
  assert.ok(validateEmailQuery(''));
  assert.ok(validateEmailQuery('doc@clinic'));
  assert.equal(validateEmailQuery('  doc@clinic.in '), null);
});

test('administrators cannot change their own role or disable themselves', () => {
  assert.equal(validateRoleChange('admin@hc.in', doctor, 'DOCTOR'), null);
  assert.ok(validateRoleChange('DOC@clinic.in', doctor, 'DOCTOR'));
  assert.ok(validateRoleChange('admin@hc.in', doctor, 'SUPERUSER'));
  assert.ok(validateRoleChange('admin@hc.in', doctor, 'PATIENT'));
  assert.ok(validateStatusChange('doc@clinic.in', doctor, false));
  assert.equal(validateStatusChange('admin@hc.in', doctor, false), null);
  assert.ok(validateStatusChange('admin@hc.in', doctor, true));
});

test('facility drafts are validated and shaped for each endpoint', () => {
  assert.equal(validateFacility(draft), null);
  assert.ok(validateFacility({ ...draft, name: 'ab' }));
  assert.ok(validateFacility({ ...draft, address: 'x' }));
  assert.ok(validateFacility({ ...draft, phone: 'call me' }));
  assert.deepEqual(facilityPayload(draft), { name: 'Care Pharmacy', address: '12 FC Road', city: 'Pune', phone: '+91 20 5550 1234', licenseNumber: 'DL-1' });
  assert.deepEqual(facilityPayload({ ...draft, kind: 'BLOOD_BANK', open24x7: true }), { name: 'Care Pharmacy', address: '12 FC Road', city: 'Pune', contactNumber: '+91 20 5550 1234', open24x7: true });
  assert.equal(roleLabel('DIAGNOSTIC_CENTER'), 'Diagnostic Center');
});

test('demo admin data is labelled as sample and changes persist', () => {
  setup();
  const state = readAdminDemo();
  assert.ok([...state.users.map(u => u.fullName), ...state.hospitals.map(h => h.name), ...state.facilities.map(f => f.name)].every(name => name.endsWith('(Sample)')));
  assert.equal(demoFindUsers('DR.MEHTA@example.test').length, 1);
  assert.equal(demoFindUsers('dr.mehta@example').length, 0);
  assert.equal(demoUpdateUser('u-101', { role: 'DOCTOR' }).role, 'DOCTOR');
  assert.equal(demoFindUsers('dr.mehta@example.test')[0].role, 'DOCTOR');
  const before = demoPendingHospitals().length;
  demoSetHospital('h-201', { verified: true });
  assert.equal(demoPendingHospitals().length, before - 1);
  const created = demoCreateFacility(draft);
  assert.equal(created.verified, false);
  assert.equal(readAdminDemo().facilities[0].id, created.id);
});
