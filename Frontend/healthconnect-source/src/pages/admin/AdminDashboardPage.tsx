import React, { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Building2, CheckCircle2, ClipboardList, Search, ShieldCheck, Store, UserCog, XCircle } from 'lucide-react';
import { Card } from '../../components/common/Card';
import { Button } from '../../components/common/Button';
import { Badge } from '../../components/common/Badge';
import { ErrorState } from '../../components/common/ErrorState';
import { LoadingSkeleton } from '../../components/common/LoadingSkeleton';
import { useAuth } from '../../auth/AuthContext';
import { adminApi } from '../../api/adminApi';
import { isDemoMode } from '../../lib/demo';
import { demoFacilities } from '../../lib/adminDemo';
import {
  ASSIGNABLE_ROLES, roleLabel, validateEmailQuery, validateFacility, validateRoleChange, validateStatusChange,
  type AdminUser, type FacilityDraft, type FacilitySummary,
} from '../../lib/adminRules';

const emptyDraft: FacilityDraft = { kind: 'PHARMACY', name: '', address: '', city: '', phone: '', licenseNumber: '', open24x7: false };
const inputClass = 'w-full rounded-xl border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-teal-500';

const StatCard: React.FC<{ icon: React.ReactNode; label: string; value: string | number; hint: string }> = ({ icon, label, value, hint }) => (
  <Card padding="sm" className="flex items-start gap-3">
    <div className="w-10 h-10 rounded-xl bg-teal-50 dark:bg-teal-900/30 text-teal-700 dark:text-teal-400 flex items-center justify-center shrink-0">{icon}</div>
    <div>
      <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">{label}</p>
      <p className="text-2xl font-black leading-tight">{value}</p>
      <p className="text-xs text-slate-500 dark:text-slate-400">{hint}</p>
    </div>
  </Card>
);

export const AdminDashboardPage: React.FC = () => {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [notice, setNotice] = useState<{ ok: boolean; text: string } | null>(null);

  const pending = useQuery({ queryKey: ['admin', 'pending-hospitals'], queryFn: () => adminApi.pendingHospitals() });
  const hospitals = pending.data?.data ?? [];

  const hospitalAction = useMutation({
    mutationFn: ({ id, verify }: { id: string; verify: boolean }) => verify ? adminApi.verifyHospital(id) : adminApi.deactivateHospital(id),
    onSuccess: (response, variables) => {
      setNotice({ ok: true, text: `${response.data.name} ${variables.verify ? 'verified' : 'deactivated'}.` });
      queryClient.invalidateQueries({ queryKey: ['admin', 'pending-hospitals'] });
    },
    onError: (error: Error) => setNotice({ ok: false, text: error.message }),
  });

  const [email, setEmail] = useState('');
  const [searchError, setSearchError] = useState<string | null>(null);
  const [users, setUsers] = useState<AdminUser[] | null>(null);
  const [roleDraft, setRoleDraft] = useState<Record<string, string>>({});
  const search = useMutation({
    mutationFn: (value: string) => adminApi.findUsers(value),
    onSuccess: response => { setUsers(response.data); setRoleDraft({}); },
    onError: (error: Error) => setSearchError(error.message),
  });
  const runSearch = (event: React.FormEvent) => {
    event.preventDefault();
    const problem = validateEmailQuery(email);
    setSearchError(problem);
    if (!problem) search.mutate(email);
  };

  const replaceUser = (updated: AdminUser) => setUsers(current => current?.map(item => item.id === updated.id ? updated : item) ?? null);
  const userAction = useMutation({
    mutationFn: ({ target, role, active }: { target: AdminUser; role?: string; active?: boolean }) =>
      role !== undefined ? adminApi.setRole(target.id, role) : adminApi.setActive(target.id, Boolean(active)),
    onSuccess: response => { replaceUser(response.data); setNotice({ ok: true, text: `${response.data.email} updated: ${roleLabel(response.data.role)}, ${response.data.active ? 'active' : 'disabled'}.` }); },
    onError: (error: Error) => setNotice({ ok: false, text: error.message }),
  });
  const changeRole = (target: AdminUser) => {
    const role = roleDraft[target.id] ?? target.role;
    const problem = validateRoleChange(user?.email, target, role);
    if (problem) setNotice({ ok: false, text: problem }); else userAction.mutate({ target, role });
  };
  const toggleActive = (target: AdminUser) => {
    const problem = validateStatusChange(user?.email, target, !target.active);
    if (problem) setNotice({ ok: false, text: problem }); else userAction.mutate({ target, active: !target.active });
  };

  const [draft, setDraft] = useState<FacilityDraft>(emptyDraft);
  const [created, setCreated] = useState<FacilitySummary[]>([]);
  const facilities = isDemoMode ? demoFacilities() : created;
  const createFacility = useMutation({
    mutationFn: (value: FacilityDraft) => adminApi.createFacility(value),
    onSuccess: response => { setCreated(current => [response.data, ...current]); setDraft(emptyDraft); setNotice({ ok: true, text: `${response.data.name} created. Verify it before it appears to patients.` }); },
    onError: (error: Error) => setNotice({ ok: false, text: error.message }),
  });
  const submitFacility = (event: React.FormEvent) => {
    event.preventDefault();
    const problem = validateFacility(draft);
    if (problem) setNotice({ ok: false, text: problem }); else createFacility.mutate(draft);
  };

  return (
    <div className="max-w-7xl mx-auto space-y-6">
      <div>
        <div className="flex items-center gap-2">
          <Badge variant="indigo">Administrator</Badge>
          {isDemoMode && <Badge variant="amber">Demo data · saved in this browser</Badge>}
        </div>
        <h1 className="text-2xl font-black mt-2 flex items-center gap-2"><ShieldCheck className="text-teal-600" />Admin dashboard</h1>
        <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">Verify facilities, manage who can access HealthConnect and onboard pharmacies and blood banks. Every action is written to the audit log.</p>
      </div>

      {notice && (
        <div role={notice.ok ? 'status' : 'alert'} className={`flex items-center gap-2 rounded-xl border p-3 text-sm ${notice.ok ? 'border-emerald-200 bg-emerald-50 text-emerald-800 dark:border-emerald-900 dark:bg-emerald-900/20 dark:text-emerald-300' : 'border-rose-200 bg-rose-50 text-rose-800 dark:border-rose-900 dark:bg-rose-900/20 dark:text-rose-300'}`}>
          {notice.ok ? <CheckCircle2 className="w-4 h-4" /> : <XCircle className="w-4 h-4" />}{notice.text}
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-3">
        <StatCard icon={<Building2 className="w-5 h-5" />} label="Awaiting verification" value={pending.isLoading ? '…' : hospitals.length} hint="Hospitals not yet visible to patients" />
        <StatCard icon={<Store className="w-5 h-5" />} label="Facilities onboarded" value={facilities.length} hint={isDemoMode ? 'Pharmacies and blood banks' : 'Created in this session'} />
        <StatCard icon={<ClipboardList className="w-5 h-5" />} label="Audit trail" value="On" hint="Role, status and facility changes are logged" />
      </div>

      <Card>
        <h2 className="text-lg font-bold flex items-center gap-2"><Building2 className="w-5 h-5 text-teal-600" />Hospital verification</h2>
        <p className="text-sm text-slate-500 mb-4">Check the registration number before verifying. Deactivating removes the hospital from every listing.</p>
        {pending.isLoading ? <LoadingSkeleton /> : pending.isError ? (
          <ErrorState message={(pending.error as Error).message} onRetry={() => pending.refetch()} />
        ) : hospitals.length === 0 ? (
          <p className="text-sm text-slate-500 py-6 text-center">No hospitals are waiting for verification.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead><tr className="text-left text-xs uppercase tracking-wide text-slate-500 border-b border-slate-200 dark:border-slate-800">
                <th className="py-2 pr-4">Hospital</th><th className="py-2 pr-4">Registration no.</th><th className="py-2 pr-4">Location</th><th className="py-2 pr-4">Submitted</th><th className="py-2 text-right">Action</th>
              </tr></thead>
              <tbody>
                {hospitals.map(hospital => (
                  <tr key={hospital.id} className="border-b border-slate-100 dark:border-slate-800 last:border-0">
                    <td className="py-3 pr-4 font-semibold">{hospital.name}<div className="text-xs font-normal text-slate-500">{hospital.phone}</div></td>
                    <td className="py-3 pr-4 font-mono text-xs">{hospital.registrationNumber || '—'}</td>
                    <td className="py-3 pr-4">{[hospital.address, hospital.city, hospital.state].filter(Boolean).join(', ')}</td>
                    <td className="py-3 pr-4">{hospital.createdAt ? new Date(hospital.createdAt).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'}</td>
                    <td className="py-3 text-right whitespace-nowrap space-x-2">
                      <Button size="sm" variant="success" isLoading={hospitalAction.isPending && hospitalAction.variables?.id === hospital.id && hospitalAction.variables.verify}
                        onClick={() => hospitalAction.mutate({ id: hospital.id, verify: true })}>Verify</Button>
                      <Button size="sm" variant="outline" onClick={() => hospitalAction.mutate({ id: hospital.id, verify: false })}>Deactivate</Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <div className="grid gap-6 lg:grid-cols-2">
        <Card>
          <h2 className="text-lg font-bold flex items-center gap-2"><UserCog className="w-5 h-5 text-teal-600" />User access</h2>
          <p className="text-sm text-slate-500 mb-4">Find a person by the exact email they signed in with, then change their role or disable the account.</p>
          <form onSubmit={runSearch} className="flex gap-2">
            <label htmlFor="admin-email" className="sr-only">Email</label>
            <input id="admin-email" className={inputClass} type="email" value={email} onChange={event => setEmail(event.target.value)} placeholder="doctor@clinic.in" />
            <Button type="submit" leftIcon={<Search className="w-4 h-4" />} isLoading={search.isPending}>Find</Button>
          </form>
          {searchError && <p role="alert" className="text-sm text-rose-600 mt-2">{searchError}</p>}
          {users && users.length === 0 && <p className="text-sm text-slate-500 mt-4">No account uses that email. The person must sign in once before you can assign a role.</p>}
          <div className="mt-4 space-y-3">
            {users?.map(target => (
              <div key={target.id} className="rounded-xl border border-slate-200 dark:border-slate-800 p-3">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="font-semibold">{target.fullName}</p>
                    <p className="text-xs text-slate-500">{target.email}</p>
                  </div>
                  <Badge variant={target.active ? 'emerald' : 'rose'}>{target.active ? 'Active' : 'Disabled'}</Badge>
                </div>
                <div className="flex flex-wrap items-center gap-2 mt-3">
                  <label htmlFor={`role-${target.id}`} className="text-xs font-semibold text-slate-500">Role</label>
                  <select id={`role-${target.id}`} className="rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2 py-1.5 text-sm"
                    value={roleDraft[target.id] ?? target.role} onChange={event => setRoleDraft(current => ({ ...current, [target.id]: event.target.value }))}>
                    {ASSIGNABLE_ROLES.map(role => <option key={role} value={role}>{roleLabel(role)}</option>)}
                  </select>
                  <Button size="sm" onClick={() => changeRole(target)}>Apply role</Button>
                  <Button size="sm" variant={target.active ? 'danger' : 'secondary'} onClick={() => toggleActive(target)}>{target.active ? 'Disable' : 'Enable'}</Button>
                </div>
              </div>
            ))}
          </div>
        </Card>

        <Card>
          <h2 className="text-lg font-bold flex items-center gap-2"><Store className="w-5 h-5 text-teal-600" />Onboard a facility</h2>
          <p className="text-sm text-slate-500 mb-4">New facilities start unverified. Link staff to them from User access once they are verified.</p>
          <form onSubmit={submitFacility} className="grid gap-3 sm:grid-cols-2">
            <label className="text-xs font-semibold text-slate-500 sm:col-span-2">Type
              <select className={inputClass + ' mt-1'} value={draft.kind} onChange={event => setDraft({ ...draft, kind: event.target.value as FacilityDraft['kind'] })}>
                <option value="PHARMACY">Pharmacy</option><option value="BLOOD_BANK">Blood bank</option>
              </select>
            </label>
            <label className="text-xs font-semibold text-slate-500 sm:col-span-2">Name
              <input className={inputClass + ' mt-1'} value={draft.name} onChange={event => setDraft({ ...draft, name: event.target.value })} />
            </label>
            <label className="text-xs font-semibold text-slate-500 sm:col-span-2">Address
              <input className={inputClass + ' mt-1'} value={draft.address} onChange={event => setDraft({ ...draft, address: event.target.value })} />
            </label>
            <label className="text-xs font-semibold text-slate-500">City
              <input className={inputClass + ' mt-1'} value={draft.city} onChange={event => setDraft({ ...draft, city: event.target.value })} />
            </label>
            <label className="text-xs font-semibold text-slate-500">Phone
              <input className={inputClass + ' mt-1'} value={draft.phone} onChange={event => setDraft({ ...draft, phone: event.target.value })} />
            </label>
            {draft.kind === 'PHARMACY' ? (
              <label className="text-xs font-semibold text-slate-500 sm:col-span-2">Drug licence number
                <input className={inputClass + ' mt-1'} value={draft.licenseNumber} onChange={event => setDraft({ ...draft, licenseNumber: event.target.value })} />
              </label>
            ) : (
              <label className="flex items-center gap-2 text-sm sm:col-span-2">
                <input type="checkbox" checked={draft.open24x7} onChange={event => setDraft({ ...draft, open24x7: event.target.checked })} />Open 24×7
              </label>
            )}
            <div className="sm:col-span-2"><Button type="submit" isLoading={createFacility.isPending}>Create facility</Button></div>
          </form>
          {facilities.length > 0 && (
            <ul className="mt-5 divide-y divide-slate-100 dark:divide-slate-800 text-sm">
              {facilities.map(facility => (
                <li key={facility.id} className="flex items-center justify-between py-2">
                  <span>{facility.name}<span className="ml-2 text-xs text-slate-500">{roleLabel(facility.type)}</span></span>
                  <Badge size="sm" variant={facility.verified ? 'emerald' : 'amber'}>{facility.verified ? 'Verified' : 'Unverified'}</Badge>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>
    </div>
  );
};
