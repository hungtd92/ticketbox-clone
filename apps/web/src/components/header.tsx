"use client";

import { Button } from "@ticketbox/ui/button";
import { Field } from "@ticketbox/ui/field";
import Link from "next/link";
import { useSession, useSignOut } from "../lib/auth";

const categories = ["Tất cả", "Nhạc sống", "Sân khấu & kịch", "Hội thảo", "Thể thao", "Khác"];
const navigationLink = "inline-flex min-h-target items-center rounded-control px-inset font-medium text-ink-2 hover:bg-bg focus-visible:outline-primary";

export function SiteHeader() {
  const { data: session } = useSession();
  const signOut = useSignOut();
  return (
    <header className="border-b border-border bg-surface">
      <div className="mx-auto flex max-w-page flex-wrap items-center gap-4 px-6 py-inset">
        <Link href="/" className="inline-flex min-h-target items-center text-logo font-bold text-ink focus-visible:outline-primary">
          Vé<span className="text-primary">Hub</span>
        </Link>
        <form action="/search" method="get" role="search" className="order-last w-full min-w-0 md:order-none md:flex-search">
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
        </form>
        <nav aria-label="Điều hướng chính" className="flex flex-wrap items-center gap-2 text-base">
          <Link href="/me/tickets" className={navigationLink}>Vé của tôi</Link>
          <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>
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
      <ul aria-label="Danh mục sự kiện" className="mx-auto flex max-w-page flex-wrap gap-2 px-6 pb-3">
        {categories.map((category) => (
          <li key={category} className="flex min-h-9 items-center rounded-full border border-border bg-surface px-inset text-ink-2">
            {category}
          </li>
        ))}
      </ul>
    </header>
  );
}
