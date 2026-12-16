import path from "node:path";
import type { NextConfig } from "next";

const config: NextConfig = {
  output: "standalone",
  // Avoid buffering proxied event streams. Public compression belongs at the ingress.
  compress: false,
  outputFileTracingRoot: path.resolve(__dirname, "../.."),
  agentRules: false,
  experimental: { agentUpgrade: false },
  transpilePackages: ["@ticketbox/api-client", "@ticketbox/ui"],
};

export default config;
