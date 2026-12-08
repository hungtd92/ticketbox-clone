"use client";

import { Button } from "@ticketbox/ui/button";
import { Field } from "@ticketbox/ui/field";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Suspense } from "react";
import { CategoryChips } from "../features/catalog/catalog-filters";
import { useSession, useSignOut } from "../lib/auth";

const navigationLink = "inline-flex min-h-target items-center rounded-control px-inset font-medium text-ink-2 hover:bg-bg focus-visible:outline-primary";

export function SiteHeader() {
  const { data: session } = useSession();
  const signOut = useSignOut();
  const pathname = usePathname();
  const isHome = pathname === "/";
  const isTickets = pathname === "/me/tickets";
  if (pathname.startsWith("/checkout/")) {
    return <header className="border-b border-border bg-surface">
      <div className="mx-auto flex max-w-page flex-wrap items-center justify-between gap-3 px-6 py-inset">
        <Link href="/" className="inline-flex min-h-target items-center text-logo font-bold text-ink focus-visible:outline-primary">
          Vé<span className="text-primary">Hub</span>
        </Link>
        <ol aria-label="Các bước mua vé" className="flex flex-wrap gap-3 text-ui">
          <li className="text-success">1. Chọn vé ✓</li>
          <li aria-current="step" className="font-semibold text-primary-ink">2. Thông tin &amp; thanh toán</li>
          <li className="text-muted">3. Nhận vé</li>
        </ol>
      </div>
    </header>;
  }
  return (
    <header className="border-b border-border bg-surface">
      <div className="mx-auto flex max-w-page flex-wrap items-center gap-4 px-6 py-inset">
        <Link href="/" className="inline-flex min-h-target items-center text-logo font-bold text-ink focus-visible:outline-primary">
          Vé<span className="text-primary">Hub</span>
        </Link>
        {!isTickets && <form action="/search" method="get" role="search" className="order-last w-full min-w-0 md:order-none md:flex-search">
          <Field
            type="search"
            name="q"
            label="Tìm sự kiện"
            hideLabel
            placeholder="Tìm sự kiện, nghệ sĩ, địa điểm"
            className="h-search-field rounded-button bg-disabled-surface"
            leadingIcon={
              <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2">
                <circle cx="11" cy="11" r="7" />
                <path d="m20 20-4-4" />
              </svg>
            }
          />
          <button type="submit" className="sr-only">Tìm kiếm</button>
        </form>}
        <nav aria-label="Điều hướng chính" className="ml-auto flex flex-wrap items-center gap-2 text-base">
          <Link href={session ? "/me/tickets" : "/login?next=/me/tickets"} aria-current={isTickets ? "page" : undefined} className={navigationLink}>Vé của tôi</Link>
          {!isTickets && <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>}
          {session?.user.role === "admin" && <Link href="/admin" className={navigationLink}>Quản trị</Link>}
          {session ? (
            <>
              <span className="break-all px-inset text-ink">{session.user.name || session.user.email}</span>
              <Button variant="secondary" disabled={signOut.isPending} onClick={() => signOut.mutate()}>
                Đăng xuất
              </Button>
              {signOut.isError && <span role="alert" className="text-danger">Không thể đăng xuất. Vui lòng thử lại.</span>}
            </>
          ) : (
            <Button asChild className="rounded-control text-base">
              <Link href="/login">Đăng nhập</Link>
            </Button>
          )}
        </nav>
      </div>
      {isHome && <Suspense><CategoryChips /></Suspense>}
    </header>
  );
}
