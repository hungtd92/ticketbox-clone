import preset, { checkinColors } from "@ticketbox/config/tailwind.preset";
import type { Config } from "tailwindcss";

export default {
  presets: [preset],
  theme: { extend: { colors: checkinColors } },
  content: ["./src/**/*.{ts,tsx}", "../../packages/ui/src/**/*.{ts,tsx}"],
} satisfies Config;
