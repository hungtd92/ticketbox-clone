"use client";

import { Button } from "@ticketbox/ui/button";

export default function EventError({ reset }: { reset: () => void }) {
  return (
    <div className="space-y-4">
      <p role="alert" className="text-danger">Không thể tải chi tiết sự kiện.</p>
      <Button variant="secondary" onClick={reset}>Thử lại</Button>
    </div>
  );
}
