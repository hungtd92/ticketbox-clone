"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { createContext, useContext, type ReactNode } from "react";
import { useSession } from "../../lib/auth";
import { adminApi } from "./api";

const AdminSession = createContext({ id: "", token: "" });

export function useAdmin() {
  const { id, token } = useContext(AdminSession);
  const api = adminApi(token);
  const key = ["admin", id];
  return { api, key };
}

export function useQueues() {
  const { api, key } = useAdmin();
  const events = useQuery({ queryKey: [...key, "events"], queryFn: api.events });
  const organizers = useQuery({ queryKey: [...key, "organizers"], queryFn: api.organizers });
  return { events, organizers };
}

function AppShell({ children }: { children: ReactNode }) {
  const path = usePathname();
  const { events, organizers } = useQueues();
  const menu = [
    { label: "Duyệt ban tổ chức", href: "/admin/organizers", count: organizers.data?.length },
    { label: "Duyệt sự kiện", href: "/admin/events", count: events.data?.length },
    { label: "Người dùng · V2" },
    { label: "Audit log", href: "/admin/audit-logs" },
  ];

  return (
    <div className="min-h-screen bg-bg md:grid md:grid-cols-[14rem_minmax(0,1fr)]">
      <aside className="border-b border-border bg-surface p-4 md:border-b-0 md:border-r">
        <Link href="/" className="inline-flex min-h-target items-center px-2 text-headline-md font-bold">
          Vé<span className="text-primary">Hub</span><span className="ml-2 text-label-sm font-medium">Admin</span>
        </Link>
        <nav aria-label="Quản trị" className="mt-3 flex flex-wrap gap-1 md:grid">
          {menu.map(({ href, label, count }) => {
            const style = "flex min-h-target items-center justify-between gap-2 rounded-md px-3 text-body-md";
            return href ? (
              <Link key={href} href={href} aria-current={path === href ? "page" : undefined}
                className={`${style} ${path === href ? "bg-primary-soft font-semibold text-primary-ink" : "hover:bg-surface-container-low"}`}>
                {label}{count !== undefined && <Badge variant="numeric">{count}</Badge>}
              </Link>
            ) : <span key={label} aria-disabled="true" className={`${style} text-disabled`}>{label}</span>;
          })}
        </nav>
      </aside>
      <main className="min-w-0 p-4 md:p-7">{children}</main>
    </div>
  );
}

export function AdminShell({ children }: { children: ReactNode }) {
  const session = useSession();
  if (session.isPending) return <p role="status" className="p-6">Đang tải phiên đăng nhập…</p>;
  if (session.isError) return <p role="alert" className="p-6">Không thể tải phiên đăng nhập.</p>;
  if (session.data?.user.role !== "admin") {
    return <main className="grid gap-4 p-6"><h1 className="text-headline-md font-bold">403 · Không có quyền truy cập</h1>
      <Link href="/" className="text-primary underline">Về trang chủ</Link>
    </main>;
  }

  return (
    <AdminSession.Provider value={{ id: session.data.user.id, token: session.data.accessToken }}>
      <AppShell>{children}</AppShell>
    </AdminSession.Provider>
  );
}
