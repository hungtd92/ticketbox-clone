"use client";

import { Button } from "@ticketbox/ui/button";
import { Icon } from "@ticketbox/ui/icon";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Suspense, useId, useRef, useState, type FormEvent, type ReactNode } from "react";
import { CategoryChips, CityOptions } from "../features/catalog/catalog-filters";
import { eventTime, searchHref } from "../features/catalog/model";
import { useShowtimeEvent } from "../features/checkout/queries";
import { useSession, useSignOut } from "../lib/auth";

const navigationLink = "inline-flex min-h-target items-center rounded-md px-gutter-md font-medium text-ink hover:bg-surface-container-low focus-visible:outline-primary";
const headerRow = "mx-auto flex max-w-page items-center gap-gutter-md px-gutter-lg py-gutter-md lg:px-section";
const headerStyle = "border-b border-border bg-surface";

export function Logo({ singleColor = false }: { singleColor?: boolean } = {}) {
  return (
    <Link href="/" aria-label="VéHub" className="inline-flex min-h-target shrink-0 items-center gap-gutter-sm rounded-md text-headline-sm font-bold focus-visible:outline-primary">
      <span className="grid size-9 place-items-center rounded-md bg-primary text-surface">
        <Icon name="confirmation_number" className="text-headline-sm" />
      </span>
      <span>Vé<span className={singleColor ? undefined : "text-primary"}>Hub</span></span>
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
        <Icon name="search" className="!text-xl leading-none" />
      </Button>
      <select name="city" aria-label="Thành phố" defaultValue={city}
        className="col-span-2 mx-gutter-md mb-gutter-xs min-h-target min-w-0 max-w-44 rounded-full border border-border bg-surface px-gutter-sm text-body-sm focus-visible:outline-primary md:col-span-1 md:col-start-2 md:row-start-1 md:m-0 md:rounded-none md:border-0 md:border-l">
        <CityOptions city={city} emptyLabel="Toàn quốc" />
      </select>
    </form>
  );
}

function BuyerNavigation({ pathname, compact }: { pathname: string; compact: boolean }) {
  const { data: session } = useSession();
  const signOut = useSignOut();
  const [open, setOpen] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const menuId = useId();
  const name = session?.user.name?.trim();
  const initial = Array.from(name || session?.user.email || "")[0]?.toLocaleUpperCase("vi");
  const isTickets = pathname === "/me/tickets";

  function ticketLink() {
    return <Link href={session ? "/me/tickets" : "/login?next=/me/tickets"} aria-current={isTickets ? "page" : undefined} className={`${navigationLink} whitespace-nowrap ${isTickets ? "!rounded-full bg-primary-soft !text-primary" : ""}`}>Vé của tôi</Link>;
  }

  return (
    <nav aria-label="Điều hướng chính" className="ml-auto flex min-w-0 items-center gap-gutter-xs text-body-sm">
      <div className={compact ? "flex" : "hidden items-center gap-gutter-xs lg:flex"}>
        {ticketLink()}
        {!compact && <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>}
        {!compact && session?.user.role === "admin" && <Link href="/admin" className={navigationLink}>Quản trị</Link>}
      </div>
      {!session && <Button asChild><Link href="/login">Đăng nhập</Link></Button>}
      {(session || !compact) && <div className={session ? "relative min-w-0" : "relative lg:hidden"}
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
          aria-label={session ? undefined : "Menu"} className={`max-w-full gap-gutter-sm rounded-full ${compact ? "px-gutter-sm text-body-sm lg:px-gutter-md" : ""}`}
          onClick={() => setOpen(!open)}>
          {session ? (
            <>
              <span aria-hidden="true" className="grid size-7 shrink-0 place-items-center rounded-full bg-ink text-background">{initial}</span>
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
            {!compact && <Link href="/org/events" className={navigationLink}>Dành cho BTC</Link>}
            {!compact && session?.user.role === "admin" && <Link href="/admin" className={navigationLink}>Quản trị</Link>}
          </div>
          {session ? (
            <button type="button" className={`${navigationLink} w-full`} disabled={signOut.isPending}
              onClick={() => signOut.mutate(undefined, { onSuccess: () => setOpen(false) })}>Đăng xuất</button>
          ) : null}
          {signOut.isError && <p role="alert" className="px-gutter-md text-danger">Không thể đăng xuất. Vui lòng thử lại.</p>}
        </div>
      </div>}
    </nav>
  );
}

export function PurchaseSteps({ step }: { step: 2 | 3 }) {
  const labels = ["Chọn vé", "Thông tin & thanh toán", "Nhận vé"];
  return <>
    <span className="text-label-md text-primary sm:hidden">Bước {step}/3</span>
    <ol aria-label="Các bước mua vé" className="sr-only gap-gutter-xl text-label-md sm:not-sr-only sm:flex">
      {labels.map((label, index) => {
        const number = index + 1;
        return <li key={label} aria-current={number === step ? "step" : undefined}
          className={number === step ? "font-semibold text-primary" : number < step ? "text-success" : "text-muted"}>
          {number}. {label}{number < step && <Icon name="check" className="ml-gutter-xs align-middle !text-base" />}
        </li>;
      })}
    </ol>
  </>;
}

type SiteHeaderProps = { variant: "minimal"; showtime: ReactNode } | { variant?: "default" | "compact" };

function QueueHeader({ showtimeId }: { showtimeId: string }) {
  const event = useShowtimeEvent(showtimeId);
  const showtime = event.data?.showtimes.find((item) => item.id === showtimeId);
  return <SiteHeader variant="minimal" showtime={showtime ? `${event.data!.title} · ${eventTime(showtime.startsAt)}` : "Phòng chờ"} />;
}

export function SiteHeader(props: SiteHeaderProps = {}) {
  const pathname = usePathname();
  const queueShowtime = /^\/queue\/([^/]+)$/.exec(pathname)?.[1];
  if (queueShowtime && props.variant !== "minimal") return <QueueHeader showtimeId={queueShowtime} />;
  const isCheckout = pathname.startsWith("/checkout/");
  const isResult = /^\/orders\/[^/]+\/result$/.test(pathname);
  if (props.variant === "minimal" || isCheckout || isResult) {
    return <header className={headerStyle}>
      <div className={`${headerRow} justify-between lg:py-gutter-lg`}>
        <Logo />
        {props.variant === "minimal"
          ? <div className="min-w-0 break-words text-right text-body-sm text-muted">{props.showtime}</div>
          : <PurchaseSteps step={isResult ? 3 : 2} />}
      </div>
    </header>;
  }
  const compact = props.variant === "compact" || pathname.startsWith("/events/") || pathname === "/me/tickets";
  const showCategories = !compact && (pathname === "/" || pathname === "/search");
  return (
    <header className={headerStyle}>
      <div className={`${headerRow} ${compact ? "gap-gutter-xs lg:py-gutter-lg" : "flex-wrap md:flex-nowrap"}`}>
        <Logo />
        {!compact && <Suspense><HeaderSearch /></Suspense>}
        <BuyerNavigation key={pathname} pathname={pathname} compact={compact} />
      </div>
      {showCategories && <div className="border-t border-border"><Suspense><CategoryChips /></Suspense></div>}
    </header>
  );
}
