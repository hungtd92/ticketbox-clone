"use server";

import { createApiClient } from "@ticketbox/api-client";
import type { CatalogFilters } from "./model";

const baseUrl = (process.env.API_BASE_URL ?? "http://127.0.0.1:8080").replace(/\/+$/, "");
const catalog = createApiClient(baseUrl);

export async function loadEventPage(filters: CatalogFilters, cursor?: string) {
  const { data } = await catalog.GET("/api/v1/events", {
    params: { query: { ...filters, cursor } },
    cache: "no-store",
  });
  if (!data) throw new Error("Không thể tải danh sách sự kiện.");
  return data;
}

export async function loadFeaturedEvent() {
  const { data, response } = await catalog.GET("/api/v1/events/featured", { cache: "no-store" });
  if (response.status === 404) return null;
  if (!data) throw new Error("Không thể tải sự kiện nổi bật.");
  return data;
}

export async function loadEventDetail(slug: string) {
  const { data, response } = await catalog.GET("/api/v1/events/{slug}", {
    params: { path: { slug } },
    fetch: (request) => fetch(request, { next: { revalidate: 60 } }),
  });
  if (response.status === 404) return null;
  if (!data) throw new Error("Không thể tải chi tiết sự kiện.");
  return data;
}
