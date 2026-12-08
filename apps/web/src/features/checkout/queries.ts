"use client";

import { useQuery } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useEffect } from "react";
import { api } from "../../lib/api";
import { useSession } from "../../lib/auth";

export function authorization(token: string) {
  return { Authorization: `Bearer ${token}` };
}

export function useBuyerSession(path: string) {
  const session = useSession();
  const router = useRouter();
  useEffect(() => {
    if (session.data === null) router.replace(`/login?next=${encodeURIComponent(path)}`);
  }, [path, router, session.data]);
  return session;
}

export function useShowtimeEvent(showtimeId?: string) {
  return useQuery({
    queryKey: ["showtime-event", showtimeId],
    enabled: Boolean(showtimeId),
    queryFn: async ({ signal }) => {
      const { data, response } = await api.GET("/api/v1/showtimes/{id}/event", {
        params: { path: { id: showtimeId! } }, signal,
      });
      if (response.status === 404) return null;
      if (!data) throw new Error("Không thể tải thông tin sự kiện.");
      return data;
    },
  });
}
