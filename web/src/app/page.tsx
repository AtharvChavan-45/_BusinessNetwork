"use client";

import Link from "next/link";
import { useState } from "react";
import { ArrowRight, Blocks, CalendarCheck, Gavel, Plus, Scale, ShieldCheck, Users } from "lucide-react";
import { PublicFooter, PublicHeader } from "@/components/public-header";
import { LinkButton } from "@/components/link-button";
import { Reveal } from "@/components/reveal";
import { useFetch } from "@/components/kit";
import { cn } from "@/lib/utils";
import type { Photo, ServiceView } from "@/lib/types";
import { useT } from "@/lib/i18n";
import { CoverPhoto, PhotoCredit } from "@/components/photos";

type Biz = { id: string; businessName: string; businessCategory: string; description: string; images?: Photo[] };

const NOTES = [
  { icon: CalendarCheck, title: "Live availability", text: "Tractors, tents, generators and more. The calendar shows what is free, limited or booked, and overbooking is blocked.", sign: "for customers", tilt: "-rotate-1", tone: "bg-card" },
  { icon: Gavel, title: "Shareholders decide", text: "New businesses, big purchases and profit sharing need a weighted shareholder vote (80% by default).", sign: "for the friends", tilt: "rotate-1", tone: "bg-sage" },
  { icon: Scale, title: "Every rupee balanced", text: "Each payment posts balanced, immutable journal entries. Monthly closing runs on the 1st, automatically.", sign: "for accountants", tilt: "rotate-1", tone: "bg-lavender" },
  { icon: Users, title: "Fair, checked pay", text: "Six salary models from verified attendance and work. Nobody approves their own salary.", sign: "for workers", tilt: "-rotate-1", tone: "bg-card" },
];

const FAQ = [
  { q: "Who owns Friends Business Network?", a: "A group of friends who invested together. Ownership comes from recorded share allotments, and each member's voting power follows the shares they hold." },
  { q: "How do I book a service?", a: "Open Services, pick a date on the colour-coded calendar, check the price and book. You can pay online or at the business; staff confirm the booking." },
  { q: "Can someone change the accounts afterwards?", a: "No. Posted journal entries are locked by the database. Mistakes are fixed with a visible reversing entry, and every change is in the audit log." },
  { q: "What goes on the blockchain?", a: "Only hashes and minimal non-personal metadata of important events. Names, phone numbers, bank details and documents never leave the company database." },
  { q: "Is this legal or tax advice?", a: "No. Voting thresholds are internal policy. Board and general meeting resolutions, filings and stamp duty still apply; the app records them as evidence." },
];

export default function Home() {
  const biz = useFetch<Biz[]>("/api/public/businesses");
  const services = useFetch<ServiceView[]>("/api/public/services");
  const { t } = useT();
  // One photo per business for the picture strip (alt text only, no names, so headings stay unique).
  const strip = (biz.data ?? []).flatMap((b) => b.images?.slice(0, 1) ?? []);

  return (
    <div className="relative flex min-h-screen flex-col overflow-x-clip">
      <PublicHeader />
      <main className="flex-1">
        {/* Hero */}
        <section className="relative px-4 pt-20 pb-16 text-center sm:pt-28">
          <div className="fbn-blob top-0 left-[8%] size-[22rem] bg-[#ffe4e1] dark:bg-coral" />
          <div className="fbn-blob top-24 right-[6%] size-[26rem] bg-[#e6e6fa] [animation-delay:-3s] dark:bg-[#8b84c4]" />
          <Reveal className="relative mx-auto max-w-6xl">
            <span className="inline-flex items-center gap-2 rounded-full border border-border/70 bg-card/70 px-3.5 py-1.5 text-xs font-medium text-muted-foreground backdrop-blur">
              <span className="size-2 rounded-full bg-emerald-500" aria-hidden="true" />
              {t("Owned by friends · run in the open")}
            </span>
            <h1 className="mt-8 text-5xl leading-[1.05] font-semibold tracking-tight text-balance sm:text-7xl xl:text-8xl">
              {t("Book local services, run a fair company")}{" "}
              <span className="ml-2 inline-block font-hand text-[1.15em] font-normal text-brand-ink">{t("together.")}</span>
            </h1>
            <p className="mx-auto mt-6 max-w-2xl text-lg text-muted-foreground sm:text-xl">
              {t("Equipment rental, catering, tents and generators, with every booking, vote, salary and rupee recorded and open to the people who own it.")}
            </p>
            <div className="mt-9 flex flex-wrap justify-center gap-3">
              <LinkButton href="/services" size="lg">
                {t("Browse services")} <ArrowRight />
              </LinkButton>
              <LinkButton href="/login" size="lg" variant="outline">
                {t("Sign in")}
              </LinkButton>
            </div>
          </Reveal>
        </section>

        {/* Horizontal service scroll */}
        <section className="py-8" aria-labelledby="book-title">
          <Reveal className="mx-auto max-w-[88rem] px-4 sm:px-6 lg:px-10">
            <h2 id="book-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("What you can book")}</h2>
            <p className="mt-1 text-sm text-muted-foreground">{t("Prices from the live catalogue. Pick one to see its calendar.")}</p>
          </Reveal>
          <div className="mt-6 flex snap-x gap-5 overflow-x-auto px-4 pb-4 [scrollbar-width:thin] scroll-px-4 sm:px-6 sm:scroll-px-6 lg:px-10 lg:scroll-px-10 min-[1504px]:px-[calc((100vw_-_88rem)/2_+_2.5rem)] min-[1504px]:scroll-px-[calc((100vw_-_88rem)/2_+_2.5rem)]">
            {(services.data ?? []).map((s) => (
              <Link
                key={s.id}
                href={`/services/${s.id}`}
                className="group flex w-80 shrink-0 snap-start sm:w-96 flex-col overflow-hidden rounded-3xl border border-border/60 bg-card shadow-soft transition-transform hover:-translate-y-1"
              >
                <CoverPhoto photo={s.images?.[0]} className="h-52 w-full transition-transform duration-500 group-hover:scale-[1.04] sm:h-60" />
                <span className="flex flex-1 flex-col justify-between gap-2 p-5">
                  <span className="text-sm text-muted-foreground">{s.priceLabel}</span>
                  <span className="text-xl leading-snug font-medium text-foreground transition-colors group-hover:text-brand-ink">{s.serviceName}</span>
                </span>
              </Link>
            ))}
            {services.loading && Array.from({ length: 4 }, (_, i) => <div key={i} className="h-80 w-80 shrink-0 sm:w-96 animate-pulse rounded-3xl bg-muted" />)}
            {services.error && <p className="text-sm text-muted-foreground">{t("Services are unavailable right now.")}</p>}
          </div>
        </section>

        {/* App preview (illustration) */}
        <section className="px-4 py-16" aria-labelledby="preview-title">
          <Reveal className="mx-auto max-w-2xl text-center">
            <h2 id="preview-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">
              {t("One place for")} <span className="font-hand text-[1.2em] font-normal text-brand-ink">{t("everyone")}</span>
            </h2>
            <p className="mt-3 text-muted-foreground">{t("Workers, shareholders and customers each get their own calm, simple view.")}</p>
          </Reveal>
          <div className="mx-auto mt-12 flex max-w-6xl items-start justify-center gap-6" aria-hidden="true">
            <Phone className="hidden translate-y-12 opacity-80 md:flex" tone="bg-sage" title={t("Today's jobs")}>
              <MockRow label={t("Tent setup · 9:00")} pill={t("Started")} />
              <MockRow label={t("Generator run · 14:00")} pill={t("Assigned")} />
              <div className="mt-auto rounded-2xl bg-card/80 p-3 text-xs text-muted-foreground">{t("Checked in at 8:52")}</div>
            </Phone>
            <Phone className="w-[300px]" tone="bg-[#fff1ef] dark:bg-[#3a2a28]" title={t("Book a date")} tall>
              <div className="grid grid-cols-7 gap-1.5 text-[10px]">
                {Array.from({ length: 28 }, (_, i) => (
                  <span key={i} className={cn("grid aspect-square place-items-center rounded-lg",
                    i < 5 ? "bg-stone-300/40 text-muted-foreground" : i % 9 === 0 ? "bg-red-300/60" : i % 5 === 0 ? "bg-amber-200/80 dark:bg-amber-400/40" : "bg-emerald-200/70 dark:bg-emerald-500/30")}>
                    {i + 1}
                  </span>
                ))}
              </div>
              <div className="mt-auto grid place-items-center pb-4">
                <span className="fbn-pulse grid size-28 place-items-center rounded-full bg-coral text-sm font-semibold text-[#292524]">{t("Book")}</span>
              </div>
            </Phone>
            <Phone className="hidden translate-y-24 opacity-80 md:flex" tone="bg-lavender" title={t("Open vote")}>
              <div className="rounded-2xl bg-card/80 p-3 text-xs">
                <div className="font-medium">{t("New business proposal")}</div>
                <div className="mt-2 h-2 overflow-hidden rounded-full bg-muted"><div className="h-full w-[70%] rounded-full bg-[#9fbfa4]" /></div>
                <div className="mt-1 text-muted-foreground">{t("70% approve · 80% needed")}</div>
              </div>
              <MockRow label={t("Your shares")} pill="20%" />
            </Phone>
          </div>
          <p className="mt-16 text-center text-xs text-muted-foreground">{t("Illustration of the app screens.")}</p>
        </section>

        {/* How it works: notes */}
        <section id="how" className="mx-auto max-w-[88rem] scroll-mt-24 px-4 py-12 sm:px-6 lg:px-10" aria-labelledby="how-title">
          <Reveal>
            <h2 id="how-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("How it works")}</h2>
          </Reveal>
          <div className="mt-8 grid gap-6 md:grid-cols-2 xl:grid-cols-4">
            {NOTES.map((n, i) => (
              <Reveal key={n.title} delay={i * 80}>
                <article className={cn("rounded-[2rem] border border-border/60 p-7 shadow-soft transition-transform hover:rotate-0", n.tilt, n.tone)}>
                  <n.icon className="size-5 text-brand-ink" aria-hidden="true" />
                  <h3 className="mt-3 text-lg font-semibold">{t(n.title)}</h3>
                  <p className="mt-2 text-muted-foreground">{t(n.text)}</p>
                  <div className="mt-5 flex items-center gap-3 text-muted-foreground">
                    <span className="h-px w-8 bg-current" aria-hidden="true" />
                    <span className="font-hand text-2xl">{t(n.sign)}</span>
                  </div>
                </article>
              </Reveal>
            ))}
          </div>
          <Reveal className="mt-6 grid gap-4 sm:grid-cols-2">
            {[{ icon: ShieldCheck, t: "Six roles, one login: switch between your dashboards." }, { icon: Blocks, t: "Hash-chained audit trail, optionally anchored on Hyperledger Fabric." }].map((x) => (
              <div key={x.t} className="flex items-center gap-3 rounded-full border border-border/60 bg-card/70 px-5 py-3 text-sm">
                <x.icon className="size-4 shrink-0 text-sage-ink" aria-hidden="true" />
                {t(x.t)}
              </div>
            ))}
          </Reveal>
        </section>

        {/* Businesses */}
        <section className="mx-auto max-w-[88rem] px-4 py-12 sm:px-6 lg:px-10" aria-labelledby="biz-title">
          <Reveal>
            <h2 id="biz-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("Our businesses")}</h2>
          </Reveal>
          <div className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-3">
            {(biz.data ?? []).map((b, i) => (
              <Reveal key={b.id} delay={(i % 3) * 80}>
                <Link href={`/services?business=${b.id}`} className="group block h-full overflow-hidden rounded-3xl border border-border/60 bg-card shadow-soft transition-transform hover:-translate-y-1">
                  <CoverPhoto photo={b.images?.[0]} className="aspect-[16/9] w-full transition-transform duration-500 group-hover:scale-[1.03]" />
                  <div className="p-6">
                    <span className="inline-block rounded-full bg-sage px-2.5 py-0.5 text-xs font-medium text-sage-ink dark:text-secondary-foreground">{b.businessCategory}</span>
                    <div className="mt-3 text-lg font-medium transition-colors group-hover:text-brand-ink">{b.businessName}</div>
                    <p className="mt-2 text-sm text-muted-foreground">{b.description}</p>
                  </div>
                </Link>
              </Reveal>
            ))}
            {biz.error && <p className="text-sm text-muted-foreground">{t("Businesses are unavailable right now ({error}).", { error: biz.error })}</p>}
          </div>
        </section>

        {/* Picture strip */}
        {strip.length > 0 && (
          <section className="mx-auto max-w-[88rem] px-4 py-12 sm:px-6 lg:px-10" aria-labelledby="pics-title">
            <Reveal className="flex flex-wrap items-end justify-between gap-2">
              <div>
                <span className="font-hand text-2xl text-brand-ink">{t("In pictures")}</span>
                <h2 id="pics-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("Real work, real places")}</h2>
                <p className="mt-1 text-sm text-muted-foreground">{t("Photos of the kind of equipment and events our businesses handle.")}</p>
              </div>
              <LinkButton href="/services" variant="outline">{t("See services")} <ArrowRight /></LinkButton>
            </Reveal>
            <div className="mt-8 grid auto-rows-[12rem] grid-cols-2 gap-4 md:grid-cols-4 xl:auto-rows-[15rem]">
              {strip.map((p, i) => (
                <figure key={p.url} className={cn("group relative overflow-hidden rounded-3xl bg-muted shadow-soft", i === 0 && "col-span-2 row-span-2")}>
                  <CoverPhoto photo={p} className="size-full transition-transform duration-700 group-hover:scale-105" />
                  <figcaption className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-black/70 to-transparent p-3 pt-8 text-white">
                    <p className="text-xs">{p.alt}</p>
                    <PhotoCredit photo={p} className="text-white/80 [&_a]:text-white" />
                  </figcaption>
                </figure>
              ))}
            </div>
          </section>
        )}

        {/* FAQ */}
        <section id="faq" className="mx-auto max-w-5xl scroll-mt-24 px-4 py-12 sm:px-6" aria-labelledby="faq-title">
          <Reveal>
            <h2 id="faq-title" className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("Questions")}</h2>
          </Reveal>
          <div className="mt-6 space-y-3">
            {FAQ.map((f) => <FaqItem key={f.q} q={t(f.q)} a={t(f.a)} />)}
          </div>
        </section>

        {/* Conversion */}
        <section className="relative px-4 py-20" aria-labelledby="join-title">
          <div className="fbn-blob top-10 left-1/4 size-80 bg-[#ffe4e1] dark:bg-coral" />
          <div className="fbn-blob right-1/4 bottom-0 size-80 bg-sage [animation-delay:-2s] dark:bg-[#4b6b52]" />
          <Reveal className="relative mx-auto max-w-3xl rounded-[3rem] border border-border/60 bg-card/80 p-10 text-center shadow-soft backdrop-blur">
            <span className="mx-auto grid size-14 place-items-center rounded-2xl bg-[#292524] dark:bg-[#f5f1ec]" aria-hidden="true">
              <span className="size-3 rounded-full bg-coral" />
            </span>
            <h2 id="join-title" className="mt-6 text-3xl font-semibold tracking-tight">{t("Ready when you are")}</h2>
            <p className="mt-2 text-muted-foreground">{t("Create a customer account to book, or sign in with the account your company gave you.")}</p>
            <div className="mt-7 flex flex-wrap justify-center gap-3">
              <LinkButton href="/signup" size="lg" variant="stone" className="transition-transform hover:scale-105">{t("Create account")}</LinkButton>
              <LinkButton href="/services" size="lg" variant="outline">{t("Browse services")}</LinkButton>
            </div>
          </Reveal>
        </section>
      </main>
      <PublicFooter />
    </div>
  );
}

function Phone({ children, className, tone, title, tall }: { children: React.ReactNode; className?: string; tone: string; title: string; tall?: boolean }) {
  return (
    <div className={cn("flex w-[280px] shrink-0 flex-col rounded-[2.75rem] border-[6px] border-card bg-card shadow-[0_30px_60px_-20px_rgb(0_0_0/0.18)]", tall ? "h-[620px]" : "h-[580px]", className)}>
      <div className={cn("flex flex-1 flex-col gap-3 rounded-[2.3rem] p-5", tone)}>
        <div className="mx-auto h-1.5 w-14 rounded-full bg-foreground/15" />
        <div className="mt-4 text-xl font-semibold tracking-tight">{title}</div>
        {children}
      </div>
    </div>
  );
}

function MockRow({ label, pill }: { label: string; pill: string }) {
  return (
    <div className="flex items-center justify-between rounded-2xl bg-card/80 p-3 text-xs">
      <span>{label}</span>
      <span className="rounded-full bg-muted px-2 py-0.5 text-muted-foreground">{pill}</span>
    </div>
  );
}

function FaqItem({ q, a }: { q: string; a: string }) {
  const [open, setOpen] = useState(false);
  const id = `faq-${q.replace(/\W+/g, "-").toLowerCase()}`;
  return (
    <div className="rounded-2xl border border-border/70 bg-card">
      <button type="button" className="flex w-full items-center justify-between gap-4 p-6 text-left font-medium" aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}>
        {q}
        <Plus className={cn("size-5 shrink-0 text-muted-foreground transition-transform duration-500", open && "rotate-45")} aria-hidden="true" />
      </button>
      <div id={id} role="region" className={cn("grid transition-[grid-template-rows] duration-500 ease-in-out", open ? "grid-rows-[1fr]" : "grid-rows-[0fr]")}>
        <div className="overflow-hidden">
          <p className="px-6 pb-6 text-muted-foreground">{a}</p>
        </div>
      </div>
    </div>
  );
}
