"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Card } from "@ticketbox/ui/card";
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

  const variant = health.isPending ? "status" : health.isError ? "error" : "success";

  return (
    <Card className="w-fit p-4">
      <p role="status"><Badge variant={variant}>{status}</Badge></p>
    </Card>
  );
}
