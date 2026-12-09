import type { Config } from "tailwindcss";

const background = "#FFFFFF";
const surfaceLow = "#F7F7F7";
const outline = "#B0B0B0";
const outlineVariant = "#EBEBEB";
const ink = "#222222";
const muted = "#6D6D6D";
const primary = "#BA0049";
const primarySoft = "#FFECEE";
const successContainer = "#DCFCE7";
const warningContainer = "#FEF3C7";
const error = "#BA1A1A";
const errorContainer = "#FFDAD6";
const darkBackground = "#0B1020";

export const colors = {
  background,
  bg: background,
  surface: background,
  "surface-container-low": surfaceLow,
  outline,
  "outline-variant": outlineVariant,
  border: { DEFAULT: outlineVariant, strong: outline },
  "on-surface": ink,
  ink: { DEFAULT: ink, 2: muted },
  "on-surface-variant": muted,
  muted,
  disabled: { DEFAULT: muted, surface: surfaceLow },
  primary: { DEFAULT: primary, ink: primary, soft: primarySoft, container: "#E31C5F" },
  "brand-coral": "#FF385C",
  "surface-variant": primarySoft,
  success: { DEFAULT: "#006D03", container: successContainer, soft: successContainer, ink: "#14532D" },
  warning: { DEFAULT: "#92400E", container: warningContainer, soft: warningContainer, ink: "#78350F" },
  error: { DEFAULT: error, container: errorContainer, ink: "#93000A" },
  danger: { DEFAULT: error, soft: errorContainer },
  "dark-background": darkBackground,
  "admin-nav": darkBackground,
  "checkin-bg": darkBackground,
};

export const checkinColors = {
  background: darkBackground,
  bg: darkBackground,
  surface: "#131A2E",
  "surface-container-low": "#1A2238",
  border: { DEFAULT: "#1E293B", strong: "#64748B" },
  ink: { DEFAULT: "#F3F4F6", 2: "#9FACBF" },
  muted: "#9FACBF",
  disabled: { DEFAULT: "#9FACBF", surface: "#232D47" },
  primary: { DEFAULT: colors.primary.container, container: "#BA0049", soft: "#8A1E3C" },
  "checkin-target": "#FFB2BD",
  "checkin-button-ink": "#FFFEFF",
  "checkin-accepted": "#006D03",
  "checkin-accepted-ink": "#FDFFF6",
  "checkin-success": "#6CDF5A",
  "checkin-used": "#92400E",
  "checkin-used-ink": "#FF9CAD",
  "checkin-wrong": "#FEF3C7",
  "checkin-wrong-ink": "#78350F",
  "checkin-rejected": "#93000A",
  "checkin-rejected-ink": "#FFDAD6",
  "checkin-error": "#FFB4AB",
};

export default {
  content: [],
  theme: {
    extend: {
      colors,
      fontFamily: {
        sans: ["var(--font-be-vietnam-pro)", "system-ui", "sans-serif"],
        mono: ["var(--font-source-code-pro)", "monospace"],
      },
      fontSize: {
        "label-sm": ["12px", { lineHeight: "16px", letterSpacing: "0.2px" }],
        "label-md": ["13px", { lineHeight: "18px", letterSpacing: "0px" }],
        "label-lg": ["14px", { lineHeight: "20px", letterSpacing: "0px" }],
        "body-sm": ["13px", { lineHeight: "18px", letterSpacing: "0px" }],
        "body-md": ["14px", { lineHeight: "20px", letterSpacing: "0px" }],
        "body-lg": ["16px", { lineHeight: "24px", letterSpacing: "0px" }],
        "title-md": ["15px", { lineHeight: "20px", letterSpacing: "0px" }],
        "title-lg": ["16px", { lineHeight: "22px", letterSpacing: "0px" }],
        "headline-sm": ["18px", { lineHeight: "24px", letterSpacing: "-0.1px" }],
        "headline-md": ["22px", { lineHeight: "28px", letterSpacing: "-0.2px" }],
        "headline-lg": ["28px", { lineHeight: "36px", letterSpacing: "-0.3px" }],
        "headline-lg-mobile": ["22px", { lineHeight: "28px", letterSpacing: "-0.2px" }],
        "display-lg": ["36px", { lineHeight: "44px", letterSpacing: "-0.5px" }],
        "display-lg-mobile": ["28px", { lineHeight: "34px", letterSpacing: "-0.3px" }],
        "mono-md": ["14px", { lineHeight: "20px", letterSpacing: "0.3px" }],
        "mono-sm": ["12px", { lineHeight: "16px", letterSpacing: "0.2px" }],
      },
      spacing: {
        "gutter-xs": "4px",
        "gutter-sm": "8px",
        "gutter-md": "12px",
        "gutter-lg": "16px",
        "gutter-xl": "24px",
        section: "40px",
        "page-margin": "24px",
        "ticket-qr": "160px",
        target: "44px",
        "checkin-camera": "290px",
        "checkin-reticle": "190px",
        "checkin-sync": "52px",
        "search-field": "46px",
      },
      borderRadius: {
        sm: "8px",
        DEFAULT: "10px",
        md: "12px",
        lg: "16px",
        xl: "24px",
      },
      boxShadow: {
        floating: "0 6px 16px rgba(0, 0, 0, 0.08)",
        subtle: "0 2px 8px rgba(0, 0, 0, 0.04)",
      },
      maxWidth: { tickets: "1000px", page: "1280px" },
      flex: { search: "1 1 320px" },
    },
  },
} satisfies Config;
