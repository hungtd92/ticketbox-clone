import type { ReactNode } from "react";
import { SiteFooter } from "../../components/footer";
import { SiteHeader } from "../../components/header";

export default function BuyerLayout({ children }: { children: ReactNode }) {
  return (
    <div className="min-h-screen">
      <SiteHeader />
      <main className="mx-auto w-full max-w-page px-6 pb-12 pt-7">{children}</main>
      <SiteFooter />
    </div>
  );
}
