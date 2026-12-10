"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { LogOut, Menu, UserRound } from "lucide-react";
import { cn } from "@/lib/utils";
import { ROLE_LABEL, ROLE_ORDER, useAuth, type Role } from "@/lib/auth";
import { NAV } from "@/lib/nav";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { ThemeToggle } from "./theme-toggle";
import { LanguageToggle } from "./language-toggle";
import { useT } from "@/lib/i18n";
import { NotificationsBell } from "./notifications-bell";
import { selectClass } from "./kit";
import { BrandMark } from "./brand";

function Brand() {
  return (
    <Link href="/" className="flex items-center gap-2.5 px-2 font-semibold tracking-tight">
      <BrandMark />
      <span className="leading-tight">
        Friends Business
        <span className="block text-xs font-normal text-muted-foreground">Network</span>
      </span>
    </Link>
  );
}

function SideNav({ role, onNavigate }: { role: Role; onNavigate?: () => void }) {
  const pathname = usePathname();
  const { t } = useT();
  return (
    <nav className="space-y-5" aria-label={t("Main")}>
      {NAV[role].map((g) => (
        <div key={g.title}>
          <div className="mb-1 px-2 text-xs font-medium tracking-wide text-muted-foreground uppercase">{t(g.title)}</div>
          <ul className="space-y-0.5">
            {g.items.map((it) => {
              const active = it.href === "/app" ? pathname === "/app" : pathname === it.href || pathname.startsWith(it.href + "/");
              const Icon = it.icon;
              return (
                <li key={it.href}>
                  <Link
                    href={it.href}
                    onClick={onNavigate}
                    aria-current={active ? "page" : undefined}
                    className={cn(
                      "flex items-center gap-2.5 rounded-full px-3 py-2 text-sm transition-colors",
                      active ? "bg-primary font-medium text-primary-foreground shadow-[0_6px_16px_-8px_var(--coral)]" : "text-foreground/75 hover:bg-sidebar-accent hover:text-foreground",
                    )}
                  >
                    <Icon className="size-4" />
                    {t(it.label)}
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );
}

export function AppShell({ children }: { children: React.ReactNode }) {
  const { user, loading, activeRole, setActiveRole, logout } = useAuth();
  const router = useRouter();
  const [mobileOpen, setMobileOpen] = useState(false);
  const { t } = useT();

  useEffect(() => {
    if (!loading && !user) {
      const next = encodeURIComponent(window.location.pathname);
      router.replace(`/login?next=${next}`);
    }
  }, [loading, user, router]);

  if (loading || !user || !activeRole) {
    return <div className="grid min-h-screen place-items-center text-sm text-muted-foreground">{t("Loading your workspace…")}</div>;
  }

  const roles = ROLE_ORDER.filter((r) => user.roles.includes(r));

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[260px_1fr]">
      <aside className="sticky top-0 hidden h-screen flex-col gap-6 overflow-y-auto border-r bg-sidebar p-4 lg:flex">
        <Brand />
        <SideNav role={activeRole} />
      </aside>

      <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
        <SheetContent side="left" className="overflow-y-auto p-4">
          <SheetHeader className="p-0">
            <SheetTitle>
              <Brand />
            </SheetTitle>
          </SheetHeader>
          <LanguageToggle className="w-fit sm:hidden" />
          <SideNav role={activeRole} onNavigate={() => setMobileOpen(false)} />
        </SheetContent>
      </Sheet>

      <div className="flex min-w-0 flex-col">
        <header className="sticky top-0 z-30 flex h-16 items-center gap-2 border-b border-border/70 bg-background/75 px-4 backdrop-blur-xl sm:px-6">
          <Button variant="ghost" size="icon" className="lg:hidden" onClick={() => setMobileOpen(true)} aria-label={t("Open menu")}>
            <Menu />
          </Button>
          <div className="flex-1" />
          {roles.length > 1 ? (
            <label className="flex items-center gap-2 text-sm">
              <span className="hidden text-muted-foreground sm:inline">{t("Dashboard as")}</span>
              <select
                aria-label={t("Switch role dashboard")}
                className={cn(selectClass, "w-40")}
                value={activeRole}
                onChange={(e) => {
                  setActiveRole(e.target.value as Role);
                  router.push("/app");
                }}
              >
                {roles.map((r) => (
                  <option key={r} value={r}>
                    {t(ROLE_LABEL[r])}
                  </option>
                ))}
              </select>
            </label>
          ) : (
            <span className="rounded-full bg-secondary px-3 py-1 text-xs font-medium text-secondary-foreground">{t(ROLE_LABEL[activeRole])}</span>
          )}
          <NotificationsBell />
          <LanguageToggle className="hidden sm:flex" />
          <ThemeToggle />
          <DropdownMenu>
            <DropdownMenuTrigger render={<Button variant="ghost" size="icon" aria-label={t("Account menu")} />}>
              <UserRound />
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="w-60">
              <div className="px-1.5 py-1 text-xs font-medium text-muted-foreground">
                <div className="truncate font-medium text-foreground">{user.fullName}</div>
                <div className="truncate text-xs font-normal">{user.email}</div>
              </div>
              <DropdownMenuSeparator />
              <DropdownMenuItem onClick={() => router.push("/app/profile")}>{t("Profile & security")}</DropdownMenuItem>
              <DropdownMenuItem onClick={() => router.push("/app/notifications")}>{t("Notifications")}</DropdownMenuItem>
              <DropdownMenuSeparator />
              <DropdownMenuItem
                onClick={async () => {
                  await logout();
                  router.replace("/login");
                }}
              >
                <LogOut /> {t("Sign out")}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </header>
        <main className="mx-auto w-full max-w-[96rem] flex-1 p-4 sm:p-6 lg:p-8">{children}</main>
      </div>
    </div>
  );
}
