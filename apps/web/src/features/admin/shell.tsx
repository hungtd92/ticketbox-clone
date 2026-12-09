"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { createContext, useContext, type ReactNode } from "react";
import { AppShell } from "../../components/app-shell";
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

function AdminNavigation({ children }: { children: ReactNode }) {
  const { events, organizers } = useQueues();
  const menu = [
    { label: "Duyệt ban tổ chức", href: "/admin/organizers", count: organizers.data?.length },
    { label: "Duyệt sự kiện", href: "/admin/events", count: events.data?.length },
    { label: "Người dùng · V2" },
    { label: "Audit log", href: "/admin/audit-logs" },
  ];

  return <AppShell variant="admin" menu={menu}>{children}</AppShell>;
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
      <AdminNavigation>{children}</AdminNavigation>
    </AdminSession.Provider>
  );
}
