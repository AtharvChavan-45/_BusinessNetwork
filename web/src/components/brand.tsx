import Link from "next/link";
import { cn } from "@/lib/utils";

/** Coral circle with a white dot, plus the wordmark. */
export function BrandMark({ className }: { className?: string }) {
  return (
    <span aria-hidden="true" className={cn("grid size-8 shrink-0 place-items-center rounded-full bg-coral shadow-[0_4px_14px_-4px_var(--coral)]", className)}>
      <span className="size-2.5 rounded-full bg-white" />
    </span>
  );
}

export function Brand({ href = "/", compact = false, large = false, sub }: { href?: string; compact?: boolean; large?: boolean; sub?: string }) {
  return (
    <Link href={href} className={cn("flex items-center gap-2.5 font-semibold tracking-tight", large && "gap-3 text-lg")}>
      <BrandMark className={large ? "size-10" : undefined} />
      <span className={cn("leading-tight", compact && "hidden sm:inline")}>
        Friends Business Network
        {sub && <span className="block text-xs font-normal text-muted-foreground">{sub}</span>}
      </span>
    </Link>
  );
}
