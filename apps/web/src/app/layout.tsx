import type { Metadata } from "next";
import { Be_Vietnam_Pro, Source_Code_Pro } from "next/font/google";
import type { ReactNode } from "react";
import { Providers } from "../components/providers";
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

export const metadata: Metadata = { title: "VéHub" };

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="vi" className={`${beVietnamPro.variable} ${sourceCodePro.variable}`}>
      <body className="bg-bg font-sans text-body-md text-ink">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}
