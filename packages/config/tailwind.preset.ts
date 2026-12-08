import type { Config } from "tailwindcss";

export default {
  content: [],
  theme: {
    extend: {
      colors: {
        bg: "#F8FAFC",
        surface: "#FFFFFF",
        border: { DEFAULT: "#E5E7EB", strong: "#D1D5DB" },
        ink: { DEFAULT: "#111827", 2: "#374151" },
        muted: "#4B5563",
        disabled: { DEFAULT: "#6B7280", surface: "#F9FAFB" },
        primary: { DEFAULT: "#4F46E5", ink: "#4338CA", soft: "#EEF2FF" },
        hero: "#1E1B4B",
        success: { DEFAULT: "#15803D", soft: "#DCFCE7", ink: "#14532D" },
        warning: { DEFAULT: "#92400E", soft: "#FEF3C7", ink: "#78350F" },
        danger: { DEFAULT: "#B91C1C", soft: "#FEE2E2" },
        "admin-nav": "#111827",
        "checkin-bg": "#0B1020",
      },
      fontFamily: { sans: ["var(--font-be-vietnam-pro)", "system-ui", "sans-serif"] },
      fontSize: {
        label: ["12px", "16px"],
        caption: ["13px", "20px"],
        ui: ["14px", "20px"],
        body: ["15px", "24px"],
        logo: ["22px", "28px"],
      },
      spacing: {
        "ticket-qr": "160px",
        inset: "14px",
        target: "44px",
        "search-field": "46px",
      },
      borderRadius: {
        control: "8px",
        button: "10px",
        card: "14px",
      },
      maxWidth: { tickets: "1000px", page: "calc(1200px + 2 * 24px)" },
      flex: { search: "1 1 320px" },
    },
  },
} satisfies Config;
