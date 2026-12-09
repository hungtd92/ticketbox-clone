import type { NextConfig } from "next";

const apiBaseUrl = (process.env.API_BASE_URL ?? "http://127.0.0.1:8080").replace(/\/+$/, "");

const config: NextConfig = {
  distDir: process.env.CHECKIN_DIST_DIR ?? ".next",
  agentRules: false,
  experimental: { agentUpgrade: false },
  transpilePackages: ["@ticketbox/api-client", "@ticketbox/ui"],
  async headers() {
    return [{ source: "/sw.js", headers: [{ key: "Cache-Control", value: "no-cache" }] }];
  },
  async rewrites() {
    return [
      { source: "/api/v1/:path*", destination: `${apiBaseUrl}/api/v1/:path*` },
      { source: "/api/:path*", destination: `${apiBaseUrl}/:path*` },
    ];
  },
};

export default config;
