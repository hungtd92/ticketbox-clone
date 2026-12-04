import preset from "@ticketbox/config/tailwind.preset";
import type { Config } from "tailwindcss";

export default {
  presets: [preset],
  content: ["./src/**/*.{ts,tsx}", "../../packages/ui/src/**/*.{ts,tsx}"],
} satisfies Config;
