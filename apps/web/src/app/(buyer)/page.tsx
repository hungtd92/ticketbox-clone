"use client";

import { useQuery } from "@tanstack/react-query";
import { checkBackendHealth } from "../../lib/api";

export default function HomePage() {
  const health = useQuery({
    queryKey: ["backend-health"],
    queryFn: ({ signal }) => checkBackendHealth(signal),
    retry: false,
  });

  const status = health.isPending
    ? "Đang kiểm tra backend"
    : health.isError
      ? "Backend không khả dụng"
      : "Backend đang hoạt động";

  return <p role="status">{status}</p>;
}
