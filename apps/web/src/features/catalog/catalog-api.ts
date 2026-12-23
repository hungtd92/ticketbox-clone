"use server";

import { createApiClient } from "@ticketbox/api-client";
import { headers } from "next/headers";
import { unstable_cache } from "next/cache";
import type { CatalogFilters } from "./model";

const baseUrl = (process.env.API_BASE_URL ?? "http://127.0.0.1:8080").replace(/\/+$/, "");
const catalog = createApiClient(baseUrl);

async function clientHeaders() {
  const chain = (await headers()).get("x-forwarded-for");
  return chain ? { "X-Forwarded-For": chain } : {};
}

export async function loadEventPage(filters: CatalogFilters, cursor?: string) {
  const { data } = await catalog.GET("/api/v1/events", {
    params: { query: { ...filters, cursor } },
    headers: await clientHeaders(),
    cache: "no-store",
  });
  if (!data) throw new Error("Không thể tải danh sách sự kiện.");
  return data;
}

export async function loadEventDetail(slug: string) {
  const forwarded = await clientHeaders();
  // Only the public detail is cached. Attribute a cache miss to the requesting client.
  return unstable_cache(async () => {
    const { data, response } = await catalog.GET("/api/v1/events/{slug}", {
      params: { path: { slug } },
      headers: forwarded,
      cache: "no-store",
    });
    if (response.status === 404) return null;
    if (!data) throw new Error("Không thể tải chi tiết sự kiện.");
    return data;
  }, [baseUrl, slug], { revalidate: 60 })();
}
