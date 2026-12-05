"use client";

import { useInfiniteQuery } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { loadEventPage } from "./catalog-api";
import { EventCard, EventResultsState } from "./event-card";
import type { CatalogFilters, EventPageData } from "./model";

export function CatalogResults({ filters, initial }: { filters: CatalogFilters; initial: EventPageData | null }) {
  const events = useInfiniteQuery({
    queryKey: ["public-events", filters],
    queryFn: ({ pageParam }) => loadEventPage(filters, pageParam),
    initialPageParam: undefined as string | undefined,
    initialData: initial ? { pages: [initial], pageParams: [undefined] } : undefined,
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    staleTime: 30_000,
    retry: false,
    enabled: initial !== null,
  });
  const cards = events.data?.pages.flatMap((page) => page.items) ?? [];

  if (!cards.length && events.isError) return <EventResultsState state="error" />;
  if (!cards.length && events.isFetching) return <EventResultsState state="loading" />;

  return (
    <div className="space-y-5">
      {cards.length ? (
        <div className="grid grid-cols-[repeat(auto-fill,minmax(min(260px,100%),1fr))] gap-5">
          {cards.map((event) => <EventCard key={event.slug} event={event} />)}
        </div>
      ) : initial ? <EventResultsState state="empty" /> : <EventResultsState state="error" />}
      {events.isFetchNextPageError && <EventResultsState state="error" />}
      {events.hasNextPage && (
        <div className="flex justify-center">
          <Button variant="secondary" disabled={events.isFetching} onClick={() => void events.fetchNextPage()}>
            {events.isFetchingNextPage ? "Đang tải…" : "Xem thêm"}
          </Button>
        </div>
      )}
    </div>
  );
}
