import type { Metadata } from "next";
import "@fontsource-variable/outfit";
import "@fontsource/reenie-beanie";
import "./globals.css";
import { Providers } from "@/components/providers";

export const metadata: Metadata = {
  title: { default: "Friends Business Network", template: "%s · Friends Business Network" },
  description: "Shareholder-governed rural services company: bookings, workers, accounting, voting and audit.",
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en" suppressHydrationWarning className="h-full antialiased">
      <body className="min-h-full bg-background font-sans text-foreground">
        <Providers>{children}</Providers>
        <div className="fbn-grain" aria-hidden="true" />
      </body>
    </html>
  );
}
