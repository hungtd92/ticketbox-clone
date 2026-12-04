import { createApiClient } from "@ticketbox/api-client";

const healthApi = createApiClient("/api");
export const api = createApiClient("");

export async function checkBackendHealth(signal: AbortSignal) {
  const { response } = await healthApi.GET("/healthz", { signal });
  if (!response.ok) {
    throw new Error(`Backend health check failed (${response.status})`);
  }
  return "UP";
}
