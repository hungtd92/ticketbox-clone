"use client";

import { Button } from "@ticketbox/ui/button";
import Link from "next/link";
import { createContext, useContext, type ReactNode } from "react";
import { AppShell } from "../../components/app-shell";
import { useSession } from "../../lib/auth";
import { organizerApi } from "./api";

const menu = [
  { label: "Sự kiện của tôi", icon: "event", href: "/org/events" },
  { label: "Dashboard suất diễn", icon: "dashboard", href: "/org/showtimes" },
  { label: "Hạng vé", icon: "sell", href: "/org/showtimes#ticket-tiers" },
  { label: "Người mua", icon: "group", href: "/org/showtimes#recent-buyers" },
  { label: "Staff check-in · V2", icon: "qr_code_scanner" },
  { label: "Hồ sơ BTC", icon: "badge", href: "/org/profile" },
];

const OrganizerSession = createContext({ id: "", token: "" });

export function useOrganizer() {
  const { id, token } = useContext(OrganizerSession);
  return { api: organizerApi(token), key: ["organizer", id] };
}

export function OrganizerShell({ children }: { children: ReactNode }) {
  const session = useSession();
  return (
    <AppShell variant="org" menu={menu}>
        {session.isPending ? <p role="status">Đang tải phiên đăng nhập…</p>
          : session.isError ? <p role="alert">Không thể tải phiên đăng nhập. <Button onClick={() => session.refetch()}>Thử lại</Button></p>
          : session.data ? (
            <OrganizerSession.Provider value={{ id: session.data.user.id, token: session.data.accessToken }}>
              {children}
            </OrganizerSession.Provider>
          ) : <Button asChild><Link href="/login">Đăng nhập để quản lý sự kiện</Link></Button>}
    </AppShell>
  );
}
