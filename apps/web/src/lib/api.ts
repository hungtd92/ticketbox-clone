import { createApiClient } from "@ticketbox/api-client";

const api = createApiClient("/api");

export async function checkBackendHealth(signal: AbortSignal) {
  const { response } = await api.GET("/healthz", { signal });
  if (!response.ok) {
    throw new Error(`Backend health check failed (${response.status})`);
  }
  return "UP";
}
