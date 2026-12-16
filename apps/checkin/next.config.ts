import path from "node:path";
import type { NextConfig } from "next";

const config: NextConfig = {
  distDir: process.env.CHECKIN_DIST_DIR ?? ".next",
  output: "standalone",
  // Avoid buffering proxied event streams. Public compression belongs at the ingress.
  compress: false,
  outputFileTracingRoot: path.resolve(__dirname, "../.."),
  agentRules: false,
  experimental: { agentUpgrade: false },
  transpilePackages: ["@ticketbox/api-client", "@ticketbox/ui"],
  async headers() {
    return [{ source: "/sw.js", headers: [{ key: "Cache-Control", value: "no-cache" }] }];
  },
};

export default config;
