import type { Metadata, Viewport } from "next";
import { Be_Vietnam_Pro, Source_Code_Pro } from "next/font/google";
import type { ReactNode } from "react";
import { checkinColors } from "@ticketbox/config/tailwind.preset";
import { Providers } from "./providers";
import "material-symbols/outlined.css";
import "./globals.css";

const beVietnamPro = Be_Vietnam_Pro({
  variable: "--font-be-vietnam-pro",
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600", "700"],
  fallback: ["system-ui", "sans-serif"],
  display: "swap",
});

const sourceCodePro = Source_Code_Pro({
  variable: "--font-source-code-pro",
  subsets: ["latin"],
  weight: ["500", "600"],
  display: "swap",
});

export const metadata: Metadata = {
  title: "VéHub Check-in",
  manifest: "/manifest.webmanifest",
  icons: "/checkin.svg",
};
export const viewport: Viewport = { themeColor: checkinColors.background };

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi" className={`${beVietnamPro.variable} ${sourceCodePro.variable}`}>
      <body className="bg-checkin-bg font-sans text-body-md text-ink antialiased">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
