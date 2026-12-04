import { Button } from "@ticketbox/ui/button";
import Link from "next/link";

export function Header() {
  return (
    <header className="border-b border-neutral-200">
      <nav aria-label="Điều hướng chính" className="mx-auto flex max-w-5xl items-center justify-between px-6 py-4">
        <Link href="/" className="font-semibold">Ticketbox</Link>
        <Button asChild>
          <Link href="/login">Đăng nhập</Link>
        </Button>
      </nav>
    </header>
  );
}
