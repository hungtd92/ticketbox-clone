import { api } from "../../lib/api";
import { ApiProblem } from "../../lib/problem";

export type ReviewTarget = "events" | "organizers";

function dataOrError<T>({ data, error }: { data?: T; error?: { code?: string } }): T {
  if (data === undefined) throw new ApiProblem(error);
  return data;
}

export function adminApi(token: string) {
  const headers = { Authorization: `Bearer ${token}` };
  return {
    async events() {
      return dataOrError(await api.GET("/api/v1/admin/events", { headers, params: { query: { status: "review" } } }));
    },
    async organizers() {
      return dataOrError(await api.GET("/api/v1/admin/organizers", { headers, params: { query: { status: "pending" } } }));
    },
    async event(id: string) {
      return dataOrError(await api.GET("/api/v1/admin/events/{id}", { headers, params: { path: { id } } }));
    },
    async audit(cursor?: string) {
      return dataOrError(await api.GET("/api/v1/admin/audit-logs", { headers, params: { query: { cursor } } }));
    },
    async review(target: ReviewTarget, id: string, note?: string) {
      const options = {
        headers,
        params: { path: { id }, header: { "Idempotency-Key": crypto.randomUUID() } },
      };
      const result = note === undefined
        ? await api.POST(target === "events" ? "/api/v1/admin/events/{id}/approve" : "/api/v1/admin/organizers/{id}/approve", options)
        : await api.POST(target === "events" ? "/api/v1/admin/events/{id}/reject" : "/api/v1/admin/organizers/{id}/reject",
          { ...options, body: { note } });
      if (!result.response.ok) throw new ApiProblem(result.error);
    },
  };
}

export type AdminApi = ReturnType<typeof adminApi>;
