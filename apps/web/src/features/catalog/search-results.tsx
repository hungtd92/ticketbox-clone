"use client";

import { useQuery } from "@tanstack/react-query";
import { createApiClient } from "@ticketbox/api-client";
import { Button } from "@ticketbox/ui/button";
import Link from "next/link";
import { EventCard, EventResultsState } from "./event-card";
import { searchHref, type CatalogFilters } from "./model";

const api = createApiClient("");
const limit = 12;

export function SearchResults({ term, filters, page }: { term: string; filters: CatalogFilters; page: number }) {
  const results = useQuery({
    queryKey: ["search-events", term, filters, page],
    queryFn: async ({ signal }) => {
      const { data, response } = await api.GET("/api/v1/search", {
        params: { query: { ...filters, q: term, page, limit } },
        signal,
        cache: "no-store",
      });
      if (response.status === 503) throw new Error("Tìm kiếm tạm thời gián đoạn. Vui lòng thử lại.");
      if (!data) throw new Error("Không thể tải kết quả tìm kiếm.");
      return data;
    },
    retry: false,
  });

  if (results.isPending) return <EventResultsState state="loading" />;
  if (results.isError) {
    return (
      <div className="space-y-3">
        <p role="alert" className="text-danger">{results.error.message}</p>
        <Button variant="secondary" onClick={() => void results.refetch()} disabled={results.isFetching}>Thử lại</Button>
      </div>
    );
  }

  const { items, total } = results.data;
  const pageCount = Math.ceil(total / limit);
  return (
    <div className="space-y-5">
      {items.length ? (
        <>
          <p className="text-body-md text-muted" role="status">{total.toLocaleString("vi-VN")} sự kiện</p>
          <div className="grid grid-cols-[repeat(auto-fill,minmax(min(260px,100%),1fr))] gap-5">
            {items.map((event) => <EventCard key={event.slug} event={event} />)}
          </div>
        </>
      ) : <p className="py-8 text-muted" role="status">Không tìm thấy sự kiện phù hợp</p>}
      {(pageCount > 1 || page > 1) && (
        <nav className="flex flex-wrap items-center justify-center gap-3" aria-label="Phân trang kết quả">
          {page > 1 && (
            <Button asChild variant="secondary">
              <Link href={searchHref(term, filters, page > pageCount ? Math.max(1, pageCount) : page - 1)}>Trang trước</Link>
            </Button>
          )}
          {page <= pageCount && <span className="text-body-md text-muted">Trang {page} / {pageCount}</span>}
          {page < pageCount && (
            <Button asChild variant="secondary">
              <Link href={searchHref(term, filters, page + 1)}>Trang sau</Link>
            </Button>
          )}
        </nav>
      )}
    </div>
  );
}
