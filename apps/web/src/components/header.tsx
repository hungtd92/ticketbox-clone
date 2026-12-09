"use client";

import { Button } from "@ticketbox/ui/button";
import { Icon } from "@ticketbox/ui/icon";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Suspense, useId, useRef, useState, type FormEvent, type ReactNode } from "react";
import { CategoryChips, CityOptions } from "../features/catalog/catalog-filters";
import { searchHref } from "../features/catalog/model";
import { useSession, useSignOut } from "../lib/auth";

const navigationLink = "inline-flex min-h-target items-center rounded-md px-gutter-md font-medium text-ink hover:bg-surface-container-low focus-visible:outline-primary";
const headerRow = "mx-auto flex max-w-page items-center gap-gutter-md px-gutter-lg py-gutter-md lg:px-section";
const headerStyle = "border-b border-border bg-surface";

function Logo() {
  return (
    <Link href="/" aria-label="VéHub" className="inline-flex min-h-target shrink-0 items-center gap-gutter-sm rounded-md text-headline-sm font-bold focus-visible:outline-primary">
      <span className="grid size-9 place-items-center rounded-md bg-primary text-surface">
        <Icon name="confirmation_number" className="text-headline-sm" />
      </span>
      <span>Vé<span className="text-primary">Hub</span></span>
    </Link>
  );
}

function HeaderSearch() {
  const params = useSearchParams();
  const router = useRouter();
  const q = params.get("q") ?? "";
  const city = params.get("city") ?? "";

  function search(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    router.push(searchHref(String(values.get("q") ?? "").trim(), {
      city: String(values.get("city") ?? "") || undefined,
    }));
  }

  return (
    <form key={JSON.stringify([q, city])} action="/search" onSubmit={search} role="search"
      className="order-last grid w-full min-w-0 grid-cols-[minmax(0,1fr)_auto] items-center gap-x-gutter-xs rounded-full border border-border bg-surface p-gutter-xs shadow-subtle md:order-none md:mx-auto md:max-w-xl md:flex-search md:grid-cols-[minmax(0,1fr)_auto_auto]">
      <input type="search" name="q" defaultValue={q} aria-label="Tìm sự kiện"
        placeholder="Tìm sự kiện, nghệ sĩ, địa điểm"
        className="min-h-target min-w-0 rounded-full bg-transparent px-gutter-lg text-body-md placeholder:text-muted focus-visible:outline-primary" />
      <Button type="submit" aria-label="Tìm kiếm" className="rounded-full px-0 md:col-start-3 md:row-start-1">
        <Icon name="search" className="text-xl leading-none" />
      </Button>
      <select name="city" aria-label="Thành phố" defaultValue={city}
        className="col-span-2 mx-gutter-md mb-gutter-xs min-h-target min-w-0 max-w-44 rounded-full border border-border bg-surface px-gutter-sm text-body-sm focus-visible:outline-primary md:col-span-1 md:col-start-2 md:row-start-1 md:m-0 md:rounded-none md:border-0 md:border-l">
        <CityOptions city={city} emptyLabel="Toàn quốc" />
      </select>
    </form>
  );
}

function BuyerNavigation({ pathname }: { pathname: string }) {
  const { data: session } = useSession();
  const signOut = useSignOut();
  const [open, setOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const menuId = useId();
  const name = session?.user.name?.trim();
  const initial = Array.from(name || session?.user.email || "")[0]?.toLocaleUpperCase("vi");
  const isTickets = pathname === "/me/tickets";

  function ticketLink() {
    return <Link href={session ? "/me/tickets" : "/login?next=/me/tickets"} aria-current={isTickets ? "page" : undefined} className={navigationLink}>Vé của tôi</Link>;
  }

  return (
    <nav aria-label="Điều hướng chính" className="ml-auto flex min-w-0 items-center gap-gutter-xs text-body-sm">
      <div className="hidden items-center gap-gutter-xs lg:flex">
        {ticketLink()}
        <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>
        {session?.user.role === "admin" && <Link href="/admin" className={navigationLink}>Quản trị</Link>}
      </div>
      {!session && <Button asChild><Link href="/login">Đăng nhập</Link></Button>}
      <div className={session ? "relative min-w-0" : "relative lg:hidden"}
        onBlur={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false);
        }}
        onKeyDown={(event) => {
          if (open && event.key === "Escape") {
            event.preventDefault();
            setOpen(false);
            trigger.current?.focus();
          }
        }}>
        <Button ref={trigger} variant="secondary" aria-expanded={open} aria-controls={menuId}
          aria-label={session ? undefined : "Menu"} className="max-w-full gap-gutter-sm rounded-full"
          onClick={() => setOpen(!open)}>
          {session ? (
            <>
              <span aria-hidden="true" className="grid size-7 shrink-0 place-items-center rounded-full bg-ink text-surface">{initial}</span>
              <span className="truncate">{name || "Tài khoản"}</span>
            </>
          ) : <Icon name="menu" />}
        </Button>
        <div id={menuId} hidden={!open}
          className="absolute right-0 z-20 mt-gutter-sm w-48 rounded-md border border-border bg-surface p-gutter-xs shadow-floating"
          onClick={(event) => {
            if (event.target instanceof Element && event.target.closest("a")) setOpen(false);
          }}>
          <div className="grid">{ticketLink()}</div>
          <div className="grid lg:hidden">
            <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>
            {session?.user.role === "admin" && <Link href="/admin" className={navigationLink}>Quản trị</Link>}
          </div>
          {session ? (
            <button type="button" className={`${navigationLink} w-full`} disabled={signOut.isPending}
              onClick={() => signOut.mutate(undefined, { onSuccess: () => setOpen(false) })}>Đăng xuất</button>
          ) : null}
          {signOut.isError && <p role="alert" className="px-gutter-md text-danger">Không thể đăng xuất. Vui lòng thử lại.</p>}
        </div>
      </div>
    </nav>
  );
}

type SiteHeaderProps = { variant: "minimal"; showtime: ReactNode } | { variant?: "default" };

export function SiteHeader(props: SiteHeaderProps = {}) {
  const pathname = usePathname();
  if (props.variant === "minimal") {
    return <header className={headerStyle}>
      <div className={`${headerRow} justify-between`}>
        <Logo />
        <div className="min-w-0 break-words text-right text-body-sm text-muted">{props.showtime}</div>
      </div>
    </header>;
  }
  if (pathname.startsWith("/checkout/")) {
    return <header className={headerStyle}>
      <div className={`${headerRow} flex-wrap justify-between`}>
        <Logo />
        <ol aria-label="Các bước mua vé" className="flex flex-wrap gap-3 text-body-md">
          <li className="text-success">1. Chọn vé ✓</li>
          <li aria-current="step" className="font-semibold text-primary-ink">2. Thông tin &amp; thanh toán</li>
          <li className="text-muted">3. Nhận vé</li>
        </ol>
      </div>
    </header>;
  }
  const showCategories = pathname === "/" || pathname === "/search";
  return (
    <header className={headerStyle}>
      <div className={`${headerRow} flex-wrap md:flex-nowrap`}>
        <Logo />
        <Suspense><HeaderSearch /></Suspense>
        <BuyerNavigation key={pathname} pathname={pathname} />
      </div>
      {showCategories && <div className="border-t border-border"><Suspense><CategoryChips /></Suspense></div>}
    </header>
  );
}
