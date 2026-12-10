"use client";

import { cn } from "@/lib/utils";
import { setLang, useLang, type Lang } from "@/lib/i18n";

const OPTIONS: { value: Lang; label: string; title: string }[] = [
  { value: "en", label: "EN", title: "English" },
  { value: "mr", label: "मराठी", title: "Marathi" },
];

/** English / मराठी switch shown in every navbar. */
export function LanguageToggle({ className }: { className?: string }) {
  const lang = useLang();
  return (
    <div role="group" aria-label="Language / भाषा" className={cn("flex shrink-0 items-center rounded-full border border-border/70 bg-card/70 p-0.5 text-xs font-medium", className)}>
      {OPTIONS.map((o) => (
        <button
          key={o.value}
          type="button"
          lang={o.value}
          title={o.title}
          aria-pressed={lang === o.value}
          onClick={() => setLang(o.value)}
          className={cn(
            "rounded-full px-2.5 py-1 transition-colors",
            lang === o.value ? "bg-foreground text-background" : "text-muted-foreground hover:text-foreground",
          )}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}
