import type { Metadata } from "next";
import type { ReactNode } from "react";
import { Header } from "../components/header";
import { Providers } from "../components/providers";
import "./globals.css";

export const metadata: Metadata = { title: "Ticketbox" };

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi">
      <body className="bg-white text-neutral-900">
        <Header />
        <main className="mx-auto max-w-5xl px-6 py-8">
          <Providers>{children}</Providers>
        </main>
      </body>
    </html>
  );
}
