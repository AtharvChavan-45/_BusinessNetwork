"use client";

import Link from "next/link";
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
  return (
    <header className="sticky top-3 z-40 px-4 pt-3 sm:px-6 lg:px-10">
      <div className="mx-auto flex h-[4.5rem] w-full max-w-[88rem] items-center gap-3 rounded-full border border-border/70 bg-card/70 py-2 pr-3 pl-5 shadow-soft backdrop-blur-xl">
        <Brand compact large />
        <nav className="flex flex-1 items-center justify-center gap-2 text-base font-medium" aria-label={t("Site")}>
          <Link href="/services" className="rounded-full px-4 py-2 text-foreground/80 transition-colors hover:bg-muted hover:text-foreground">{t("Services")}</Link>
          <Link href="/#how" className="hidden rounded-full px-4 py-2 text-foreground/80 transition-colors hover:bg-muted hover:text-foreground lg:inline">{t("How it works")}</Link>
          <Link href="/#faq" className="hidden rounded-full px-4 py-2 text-foreground/80 transition-colors hover:bg-muted hover:text-foreground lg:inline">{t("FAQ")}</Link>
        </nav>
        <LanguageToggle />
        <ThemeToggle />
        {user ? (
          <LinkButton variant="stone" size="lg" href="/app">{t("Open dashboard")}</LinkButton>
        ) : (
          <>
            <LinkButton variant="ghost" size="lg" href="/login" className="hidden md:inline-flex">{t("Sign in")}</LinkButton>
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
