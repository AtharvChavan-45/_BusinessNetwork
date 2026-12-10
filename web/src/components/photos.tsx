"use client";

/* eslint-disable @next/next/no-img-element -- photos are admin-provided external https links (any host), shown as-is */
import { useState } from "react";
import { ArrowUp, ExternalLink, ImageIcon, ImageOff, Plus, Trash2 } from "lucide-react";
import { cn } from "@/lib/utils";
import { api } from "@/lib/api";
import { useT } from "@/lib/i18n";
import type { Photo } from "@/lib/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { ErrorBox, runAction } from "./kit";

/** One photo that fills its box; falls back to a soft placeholder when missing or broken. */
export function CoverPhoto({ photo, className, sizes = "small" }: { photo?: Photo | null; className?: string; sizes?: "small" | "large" }) {
  const [broken, setBroken] = useState(false);
  if (!photo || broken) {
    return (
      <div className={cn("grid place-items-center bg-gradient-to-br from-[#ffe4e1] via-sage to-lavender text-muted-foreground dark:from-[#3a2a28] dark:via-[#2c3a2f] dark:to-[#2f2c3a]", className)} aria-hidden="true">
        {broken ? <ImageOff className="size-6 opacity-60" /> : <ImageIcon className="size-6 opacity-60" />}
      </div>
    );
  }
  return (
    <img
      src={photo.url}
      alt={photo.alt}
      loading={sizes === "large" ? "eager" : "lazy"}
      decoding="async"
      referrerPolicy="no-referrer"
      onError={() => setBroken(true)}
      className={cn("object-cover", className)}
    />
  );
}

/** Credit line: "Artist · Licence · Wikimedia Commons" plus a link to the source page. */
export function PhotoCredit({ photo, className }: { photo: Photo; className?: string }) {
  const { t } = useT();
  if (!photo.credit && !photo.sourceUrl) return null;
  return (
    <p className={cn("text-xs text-muted-foreground", className)}>
      {t("Photo")}: {photo.credit ?? "—"}
      {photo.sourceUrl && (
        <>
          {" · "}
          <a href={photo.sourceUrl} target="_blank" rel="noopener noreferrer" className="inline-flex items-center gap-0.5 underline underline-offset-2 hover:text-foreground">
            {t("Source")} <ExternalLink className="size-3" aria-hidden="true" />
          </a>
        </>
      )}
    </p>
  );
}

/** Large photo with thumbnails and per-photo credit. */
export function Gallery({ photos, className }: { photos: Photo[]; className?: string }) {
  const { t } = useT();
  const [i, setI] = useState(0);
  if (!photos.length) return null;
  const current = photos[Math.min(i, photos.length - 1)];
  return (
    <figure className={cn("space-y-3", className)} aria-label={t("Photos")}>
      <div className="relative overflow-hidden rounded-3xl border border-border/60 bg-muted shadow-soft">
        <CoverPhoto key={current.url} photo={current} sizes="large" className="aspect-[16/10] w-full" />
        {photos.length > 1 && (
          <span className="absolute top-3 right-3 rounded-full bg-black/55 px-2.5 py-0.5 text-xs text-white backdrop-blur">
            {t("Photo {n} of {total}", { n: i + 1, total: photos.length })}
          </span>
        )}
      </div>
      {photos.length > 1 && (
        <div className="flex gap-2 overflow-x-auto pb-1">
          {photos.map((p, k) => (
            <button
              key={p.url}
              type="button"
              onClick={() => setI(k)}
              aria-label={t("Show photo {n}", { n: k + 1 })}
              aria-pressed={k === i}
              className={cn("shrink-0 overflow-hidden rounded-xl border-2 transition-opacity", k === i ? "border-primary" : "border-transparent opacity-70 hover:opacity-100")}
            >
              <CoverPhoto photo={p} className="h-16 w-24" />
            </button>
          ))}
        </div>
      )}
      <figcaption className="space-y-0.5">
        <p className="text-sm">{current.alt}</p>
        <PhotoCredit photo={current} />
      </figcaption>
    </figure>
  );
}

type Draft = { url: string; alt: string; credit: string; sourceUrl: string };
const blank = (): Draft => ({ url: "", alt: "", credit: "", sourceUrl: "" });

/** Admin dialog to edit a service's or business's photo gallery. */
export function PhotoEditor({ name, photos, endpoint, onDone }: { name: string; photos?: Photo[] | null; endpoint: string; onDone?: () => void }) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  const [rows, setRows] = useState<Draft[]>([]);
  const [err, setErr] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const start = () => {
    setRows((photos ?? []).map((p) => ({ url: p.url, alt: p.alt, credit: p.credit ?? "", sourceUrl: p.sourceUrl ?? "" })));
    setErr(null);
    setOpen(true);
  };
  const set = (k: number, patch: Partial<Draft>) => setRows((r) => r.map((x, j) => (j === k ? { ...x, ...patch } : x)));

  const save = async () => {
    const clean = rows.filter((r) => r.url.trim() || r.alt.trim());
    for (const r of clean) {
      if (!/^https:\/\/\S+$/i.test(r.url.trim())) return setErr(t("Image URL (https://…)"));
      if (!r.alt.trim()) return setErr(t("{field} is required", { field: t("Description for screen readers") }));
    }
    setBusy(true);
    setErr(null);
    const ok = await runAction(
      () => api.put(endpoint, { images: clean.map((r) => ({ url: r.url.trim(), alt: r.alt.trim(), credit: r.credit.trim() || null, sourceUrl: r.sourceUrl.trim() || null })) }),
      "Photos saved",
    );
    setBusy(false);
    if (ok) {
      setOpen(false);
      onDone?.();
    }
  };

  return (
    <>
      <Button size="xs" variant="outline" onClick={start}>
        <ImageIcon /> {t("Photos")} ({photos?.length ?? 0})
      </Button>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>{t("Photos for {name}", { name })}</DialogTitle>
            <DialogDescription>
              {t("Add up to 8 https:// image links. The first photo is the cover. Use only images you are allowed to use, and give credit.")}
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-4">
            {rows.length === 0 && <p className="text-sm text-muted-foreground">{t("No photos yet.")}</p>}
            {rows.map((r, k) => (
              <div key={k} className="flex gap-3 rounded-2xl border p-3">
                <CoverPhoto photo={r.url.startsWith("https://") ? { url: r.url, alt: r.alt } : null} className="size-20 shrink-0 rounded-xl" />
                <div className="grid flex-1 gap-2">
                  <Input aria-label={t("Image URL (https://…)")} placeholder={t("Image URL (https://…)")} value={r.url} onChange={(e) => set(k, { url: e.target.value })} />
                  <Input aria-label={t("Description for screen readers")} placeholder={t("Description for screen readers")} value={r.alt} onChange={(e) => set(k, { alt: e.target.value })} />
                  <div className="grid gap-2 sm:grid-cols-2">
                    <Input aria-label={t("Credit (photographer · licence)")} placeholder={t("Credit (photographer · licence)")} value={r.credit} onChange={(e) => set(k, { credit: e.target.value })} />
                    <Input aria-label={t("Source page (optional)")} placeholder={t("Source page (optional)")} value={r.sourceUrl} onChange={(e) => set(k, { sourceUrl: e.target.value })} />
                  </div>
                </div>
                <div className="flex flex-col gap-1">
                  <Button size="icon-sm" variant="ghost" disabled={k === 0} aria-label={t("Move up")} onClick={() => setRows((x) => { const y = [...x]; [y[k - 1], y[k]] = [y[k], y[k - 1]]; return y; })}>
                    <ArrowUp />
                  </Button>
                  <Button size="icon-sm" variant="ghost" aria-label={t("Remove")} onClick={() => setRows((x) => x.filter((_, j) => j !== k))}>
                    <Trash2 />
                  </Button>
                </div>
              </div>
            ))}
            {rows.length < 8 && (
              <Button variant="outline" size="sm" onClick={() => setRows((x) => [...x, blank()])}>
                <Plus /> {t("Add photo")}
              </Button>
            )}
            {err && <ErrorBox message={err} />}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setOpen(false)}>{t("Cancel")}</Button>
            <Button onClick={save} disabled={busy}>{t("Save photos")}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
