import { toast } from '@spartan-ng/brain/sonner';

/** Announce one dismissible operation result; untimed messages stay until dismissed. */
export function notify(message: string, duration = Number.POSITIVE_INFINITY): void {
  toast(message, {
    id: 'finance-notification',
    duration,
    important: !Number.isFinite(duration),
    cancel: { label: 'Dismiss' },
    classes: { toast: 'finance-toast', cancelButton: 'finance-toast-dismiss' },
  });
}
