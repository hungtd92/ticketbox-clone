import { createApiClient, type components } from "@ticketbox/api-client";

import { ApiProblem } from "./problem";
export { ApiProblem } from "./problem";

type Session = components["schemas"]["AuthSession"];

export const api = createApiClient("");
export const command = () => ({ header: { "Idempotency-Key": crypto.randomUUID() } });

let session: Session | null = null;
let refreshing: Promise<Session | null> | undefined;

export function setSession(value: Session | null) {
  session = value;
}

function refresh() {
  async function request() {
    const { data, response } = await api.POST("/api/v1/auth/refresh", { params: command() });
    if (!data && response.status !== 401) throw new ApiProblem();
    setSession(data ?? null);
    return session;
  }
  return refreshing ??= (async () => navigator.locks ? await navigator.locks.request("vehub-auth", request) : await request())()
    .finally(() => { refreshing = undefined; });
}

export class LoginRequired extends Error {
  constructor() { super("Vui lòng đăng nhập lại để đồng bộ."); }
}

export async function authorized<T extends { response: Response }>(
  staffId: string | undefined, request: (headers: HeadersInit) => Promise<T>,
) {
  let current = session ?? await refresh();
  if (!current || (staffId && current.user.id !== staffId)) throw new LoginRequired();
  let result = await request({ Authorization: `Bearer ${current.accessToken}` });
  if (result.response.status === 401) {
    current = session && session.accessToken !== current.accessToken ? session : await refresh();
    if (!current || (staffId && current.user.id !== staffId)) throw new LoginRequired();
    result = await request({ Authorization: `Bearer ${current.accessToken}` });
    if (result.response.status === 401) throw new LoginRequired();
  }
  return { ...result, staff: { id: current.user.id, name: current.user.name } };
}
