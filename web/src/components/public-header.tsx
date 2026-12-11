"use client";

import Link from "next/link";
import { LayoutDashboard } from "lucide-react";
import { useAuth } from "@/lib/auth";
import { Brand } from "./brand";
import { LinkButton } from "./link-button";
import { ThemeToggle } from "./theme-toggle";
import { LanguageToggle } from "./language-toggle";
import { useT } from "@/lib/i18n";

/** Floating pill navigation used on public pages. */
export function PublicHeader() {
  const { user } = useAuth();
  const { t } = useT();
  const link = "rounded-full px-2.5 py-2 text-foreground/80 transition-colors hover:bg-muted hover:text-foreground sm:px-4";
  return (
    <header className="sticky top-3 z-40 px-3 pt-3 sm:px-6 lg:px-10">
      <div className="mx-auto flex h-14 w-full max-w-[88rem] min-w-0 items-center gap-1.5 rounded-full border border-border/70 bg-card/70 py-2 pr-2 pl-3 shadow-soft backdrop-blur-xl sm:h-[4.5rem] sm:gap-3 sm:pr-3 sm:pl-5">
        <Brand compact large />
        <nav className="flex min-w-0 flex-1 items-center justify-center gap-1 text-sm font-medium sm:gap-2 sm:text-base" aria-label={t("Site")}>
          <Link href="/services" className={link}>{t("Services")}</Link>
          <Link href="/#how" className={`hidden lg:inline ${link}`}>{t("How it works")}</Link>
          <Link href="/#faq" className={`hidden lg:inline ${link}`}>{t("FAQ")}</Link>
        </nav>
        <LanguageToggle />
        <ThemeToggle />
        {user ? (
          <>
            {/* Phones: icon only, so the bar never overflows */}
            <LinkButton variant="stone" size="icon-lg" href="/app" className="sm:hidden" aria-label={t("Open dashboard")} title={t("Open dashboard")}>
              <LayoutDashboard />
            </LinkButton>
            <LinkButton variant="stone" size="lg" href="/app" className="hidden sm:inline-flex">{t("Open dashboard")}</LinkButton>
          </>
        ) : (
          <>
            {/* Phones: one compact Sign in button; Create account is on the login page */}
            <LinkButton variant="stone" size="sm" href="/login" className="sm:hidden">{t("Sign in")}</LinkButton>
            <LinkButton variant="ghost" size="lg" href="/login" className="hidden sm:inline-flex">{t("Sign in")}</LinkButton>
            <LinkButton variant="stone" size="lg" href="/signup" className="hidden sm:inline-flex">{t("Create account")}</LinkButton>
          </>
        )}
      </div>
    </header>
  );
}

export function PublicFooter() {
  const { t } = useT();
  return (
    <footer className="mt-16 border-t border-border/70 py-8 text-center text-xs text-muted-foreground">
      <p>{t("Friends Business Network · Owned by its members, run in the open.")}</p>
      <p className="mt-1">{t("Demo records are fictional and labelled “(Demo)”.")}</p>
      <p className="mt-1">{t("Service photos: Wikimedia Commons contributors, credited on each service page.")}</p>
    </footer>
  );
}
