import config from "@ticketbox/config/eslint.mjs";

const webConfig = [...config, { ignores: [".next/**", ".next-e2e/**", "next-env.d.ts"] }];
export default webConfig;
