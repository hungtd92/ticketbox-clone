"use client";

import { useQuery } from "@tanstack/react-query";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { useState } from "react";
import { useAdmin } from "./shell";

const dateTime = new Intl.DateTimeFormat("vi-VN", {
  dateStyle: "short", timeStyle: "medium", timeZone: "Asia/Ho_Chi_Minh",
});
const headings = ["Thời gian", "Người thực hiện", "Hành động", "Đối tượng", "Ghi chú"];

export function AuditPage() {
  const { api, key } = useAdmin();
  const [history, setHistory] = useState<string[]>([]);
  const cursor = history.at(-1);
  const audit = useQuery({ queryKey: [...key, "audit", cursor], queryFn: () => api.audit(cursor) });
  const next = audit.data?.nextCursor;

  return (
    <div className="grid gap-4">
      <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">Audit log</h1>
      {audit.isPending && <p role="status">Đang tải nhật ký…</p>}
      {audit.isError && <p role="alert">{audit.error.message}</p>}
      {audit.data && <Card className="overflow-x-auto rounded-xl" role="region" aria-label="Bảng audit log" tabIndex={0}>
        <table className="w-full text-left text-body-md">
          <thead className="bg-surface-container-low text-label-sm uppercase text-muted">
            <tr>{headings.map((heading) => <th key={heading} scope="col" className="p-3">{heading}</th>)}</tr>
          </thead>
          <tbody>
            {audit.data.items.map((entry) => <tr key={entry.id} className="border-t border-border">
              <td className="whitespace-nowrap p-3 tabular-nums">{dateTime.format(new Date(entry.createdAt))}</td>
              <td className="p-3">{entry.actorUserId}</td>
              <td className="whitespace-nowrap p-3">{{ approve: "Duyệt", reject: "Từ chối", reindex: "Tạo lại chỉ mục" }[entry.action]}</td>
              <td className="p-3">{{ event: "Sự kiện", organizer: "Ban tổ chức", search: "Tìm kiếm" }[entry.targetType]}<br />{entry.targetId}</td>
              <td className="min-w-36 whitespace-pre-wrap break-words p-3">{entry.note || "—"}</td>
            </tr>)}
            {audit.data.items.length === 0 && <tr><td colSpan={headings.length} className="p-3">Chưa có nhật ký.</td></tr>}
          </tbody>
        </table>
      </Card>}
      <div className="flex gap-2">
        <Button variant="secondary" disabled={!history.length} onClick={() => setHistory(history.slice(0, -1))}>Trang trước</Button>
        <Button variant="secondary" disabled={!next} onClick={() => next && setHistory([...history, next])}>Trang sau</Button>
      </div>
    </div>
  );
}
