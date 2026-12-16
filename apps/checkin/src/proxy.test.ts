// @vitest-environment node
import { NextRequest } from "next/server";
import { afterEach, expect, it, vi } from "vitest";
import { GET } from "./app/healthz/route";
import { proxy } from "./proxy";

afterEach(() => { vi.unstubAllEnvs(); });

it("reads the image revision and upstream at runtime", () => {
  vi.stubEnv("LOCAL_API_PROXY", "true");
  vi.stubEnv("APP_VERSION", "1234567");
  expect(GET().headers.get("X-App-Version")).toBe("1234567");
  for (const host of ["staging", "production"]) {
    vi.stubEnv("API_BASE_URL", "http://" + host + ":8080/");
    for (const [path, dest] of [["/.well-known/jwks.json", "/.well-known/jwks.json"], ["/api/healthz", "/healthz"], ["/api/v1/events?q=x", "/api/v1/events?q=x"]]) {
      const response = proxy(new NextRequest("https://example.org" + path));
      expect(response.headers.get("x-middleware-rewrite")).toBe("http://" + host + ":8080" + dest);
    }
  }
});

it("leaves routing to the ingress when the local proxy is disabled", () => {
  vi.stubEnv("LOCAL_API_PROXY", "false");
  const response = proxy(new NextRequest("https://example.org/api/v1/events"));
  expect(response.headers.has("x-middleware-rewrite")).toBe(false);
});
