import type { ReactNode } from "react";
import { SiteFooter } from "../../components/footer";
import { SiteHeader } from "../../components/header";

export default function BuyerLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-screen flex-col">
      <SiteHeader />
      <main className="mx-auto w-full max-w-page flex-1 px-gutter-lg pb-gutter-xl pt-gutter-xl lg:px-section lg:py-8">{children}</main>
      <SiteFooter />
    </div>
  );
}
