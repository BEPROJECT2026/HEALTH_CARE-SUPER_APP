import React, { useState } from 'react';
import { Bell, Siren } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import type { AppNotification } from '../../types';
import { safeNotificationRoute } from '../../lib/emergencyRules';
import { appointmentApi } from '../../api/appointmentApi';
import { errorMessage } from '../../lib/request';

export interface NotificationItemProps {
  notification: AppNotification;
  onMarkRead?: (id: string) => void;
  onClick?: (notification: AppNotification) => void;
  busy?: boolean;
}

/** Appointment id for a booking notification that the patient may still cancel, else null. */
export function cancellableAppointmentId(notification: AppNotification): string | null {
  if (notification.type !== 'AppointmentBooked') return null;
  const match = /^\/app\/appointments\/([A-Za-z0-9_-]+)$/.exec(notification.actionUrl ?? '');
  return match ? match[1] : null;
}

export const NotificationItem: React.FC<NotificationItemProps> = ({ notification, onMarkRead, onClick, busy }) => {
  const route = safeNotificationRoute(notification.actionUrl);
  const Icon = notification.type.startsWith('Emergency') ? Siren : Bell;
  const appointmentId = cancellableAppointmentId(notification);
  const [confirming, setConfirming] = useState(false);
  const queryClient = useQueryClient();
  const cancel = useMutation({
    mutationFn: (id: string) => appointmentApi.cancelAppointment(id, 'Cancelled from notification'),
    onSuccess: () => {
      setConfirming(false);
      queryClient.invalidateQueries({ queryKey: ['appointments'] });
      queryClient.invalidateQueries({ queryKey: ['notifications'] });
      if (!notification.read) onMarkRead?.(notification.id);
    },
  });

  return <article className={'p-4 rounded-xl border flex items-start gap-3 ' + (notification.read ? 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800' : 'bg-teal-50 dark:bg-teal-950 border-teal-200 dark:border-teal-800')}>
    <Icon className="w-5 h-5 shrink-0 text-teal-600 mt-1" />
    <div className="min-w-0 flex-1 space-y-2">
      <h3 className="text-sm font-bold">{notification.title}{!notification.read && <span className="ml-2 text-xs text-teal-700 dark:text-teal-300">Unread</span>}</h3>
      <p className="text-sm text-slate-600 dark:text-slate-300 break-words">{notification.message}</p>
      <time className="block text-xs text-slate-500" dateTime={notification.createdAt}>{new Date(notification.createdAt).toLocaleString()}</time>
      <div className="flex flex-wrap items-center gap-4 text-xs">
        {route && <Link className="text-teal-700 dark:text-teal-300 underline" to={route} onClick={() => onClick?.(notification)}>View related item</Link>}
        {!notification.read && onMarkRead && <button className="text-teal-700 dark:text-teal-300 underline disabled:opacity-50" disabled={busy} onClick={() => onMarkRead(notification.id)}>Mark as read</button>}
        {appointmentId && !cancel.isSuccess && !confirming && (
          <button type="button" className="rounded-lg border border-rose-300 text-rose-700 dark:border-rose-700 dark:text-rose-300 px-3 py-1.5 font-semibold hover:bg-rose-50 dark:hover:bg-rose-950" onClick={() => { cancel.reset(); setConfirming(true); }}>
            Cancel appointment
          </button>
        )}
      </div>
      {appointmentId && confirming && (
        <div className="flex flex-wrap items-center gap-3 rounded-lg bg-rose-50 dark:bg-rose-950 p-3 text-xs" role="group" aria-label="Confirm cancellation">
          <span className="text-rose-900 dark:text-rose-200 font-semibold">Cancel this appointment?</span>
          <button type="button" className="rounded-lg bg-rose-600 text-white px-3 py-1.5 font-semibold disabled:opacity-50" disabled={cancel.isPending} onClick={() => cancel.mutate(appointmentId)}>
            {cancel.isPending ? 'Cancelling...' : 'Yes, cancel it'}
          </button>
          <button type="button" className="underline text-slate-600 dark:text-slate-300" disabled={cancel.isPending} onClick={() => setConfirming(false)}>Keep it</button>
        </div>
      )}
      {cancel.isSuccess && <p role="status" className="text-xs font-semibold text-emerald-700 dark:text-emerald-300">Appointment cancelled. It now shows under Appointments &gt; Cancelled.</p>}
      {cancel.isError && <p role="alert" className="text-xs text-rose-700 dark:text-rose-300">{errorMessage(cancel.error)}</p>}
    </div>
  </article>;
};
