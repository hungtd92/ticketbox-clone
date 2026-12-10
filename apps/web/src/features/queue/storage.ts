import type { components } from "@ticketbox/api-client";

type Selection = { key: string; items: components["schemas"]["CreateHoldRequest"]["items"] };
type Admission = { token: string; expiresAt: string };

function key(kind: string, userId: string, showtimeId: string) {
  return `queue:${kind}:${userId}:${showtimeId}`;
}

function read<T>(kind: string, userId: string, showtimeId: string): T | undefined {
  const value = sessionStorage.getItem(key(kind, userId, showtimeId));
  return value ? JSON.parse(value) as T : undefined;
}

function write(kind: string, userId: string, showtimeId: string, value: unknown) {
  const storageKey = key(kind, userId, showtimeId);
  if (value === undefined) sessionStorage.removeItem(storageKey);
  else sessionStorage.setItem(storageKey, JSON.stringify(value));
}

export function queueEntry(userId: string, showtimeId: string) {
  return {
    id: () => read<string>("id", userId, showtimeId),
    setId: (id?: string) => write("id", userId, showtimeId, id),
    selection: () => read<Selection>("selection", userId, showtimeId),
    setSelection: (selection?: Selection) => write("selection", userId, showtimeId, selection),
    token: () => {
      const admission = read<Admission>("admission", userId, showtimeId);
      return admission && Date.parse(admission.expiresAt) > Date.now() ? admission.token : undefined;
    },
    setAdmission: (admission?: Admission) => write("admission", userId, showtimeId, admission),
  };
}
