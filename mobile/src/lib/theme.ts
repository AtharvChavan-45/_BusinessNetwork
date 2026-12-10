import { useColorScheme } from "react-native";

const light = {
  // Warm two-colour theme shared with the web app: coral (primary) + sage (secondary) on warm paper.
  bg: "#fdfcf8", card: "#ffffff", text: "#292524", muted: "#78716c", border: "#e9e6e1", primary: "#ffb7b2", primaryText: "#292524",
  secondary: "#e8efe8", secondaryText: "#33483a", accentInk: "#b4473c",
  good: "#047857", goodBg: "#d1fae5", warn: "#92400e", warnBg: "#fef3c7", bad: "#b91c1c", badBg: "#fee2e2", info: "#1d4ed8",
  avail: { GREEN: "#16a34a", YELLOW: "#eab308", RED: "#dc2626", GREY: "#9ca3af" } as Record<string, string>,
};
const dark: typeof light = {
  bg: "#1c1917", card: "#25211f", text: "#f5f1ec", muted: "#a8a29e", border: "#3a3431", primary: "#ffb7b2", primaryText: "#292524",
  secondary: "#2c3a30", secondaryText: "#d4e4d5", accentInk: "#ffb7b2",
  good: "#6ee7b7", goodBg: "#064e3b", warn: "#fcd34d", warnBg: "#422006", bad: "#fca5a5", badBg: "#450a0a", info: "#93c5fd",
  avail: { GREEN: "#22c55e", YELLOW: "#facc15", RED: "#ef4444", GREY: "#4b5563" },
};
export type Theme = typeof light;
export function useTheme(): Theme {
  return useColorScheme() === "dark" ? dark : light;
}
