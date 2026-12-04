import config from "@ticketbox/config/eslint.mjs";

const webConfig = [...config, { ignores: [".next/**", "next-env.d.ts"] }];
export default webConfig;
