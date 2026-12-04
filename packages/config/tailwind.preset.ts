import type { Config } from "tailwindcss";

export default {
  content: [],
  theme: {
    extend: {
      colors: {
        brand: { DEFAULT: "#18181b", foreground: "#fafafa" },
      },
    },
  },
} satisfies Config;
