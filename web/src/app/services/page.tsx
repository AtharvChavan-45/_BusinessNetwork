"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import { Search } from "lucide-react";
import { PublicFooter, PublicHeader } from "@/components/public-header";
import { Async, selectClass, useFetch } from "@/components/kit";
import { Card, CardContent } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { label } from "@/lib/format";
import type { ServiceView } from "@/lib/types";
import { useQueryParam } from "@/hooks/use-client";
import { useT } from "@/lib/i18n";
import { CoverPhoto } from "@/components/photos";

type Biz = { id: string; businessName: string };

export default function ServicesPage() {
  const { t } = useT();
  const [q, setQ] = useState("");
  const fromUrl = useQueryParam("business");
  const [picked, setBusiness] = useState<string | null>(null);
  const business = picked ?? fromUrl ?? "";
  const services = useFetch<ServiceView[]>("/api/public/services");
  const biz = useFetch<Biz[]>("/api/public/businesses");
  const list = useMemo(
    () =>
      (services.data ?? []).filter(
        (s) =>
          (!business || s.businessId === business) &&
          (!q || `${s.serviceName} ${s.description} ${s.businessName}`.toLowerCase().includes(q.toLowerCase())),
      ),
    [services.data, q, business],
  );

  return (
    <div className="flex min-h-screen flex-col">
      <PublicHeader />
      <main className="mx-auto w-full max-w-[88rem] flex-1 px-4 py-10 sm:px-6 lg:px-10">
        <h1 className="text-3xl font-semibold tracking-tight sm:text-4xl">{t("Services")}</h1>
        <p className="mt-1 text-muted-foreground">{t("Pick a service to see live availability and book.")}</p>
        <div className="mt-6 flex flex-col gap-3 sm:flex-row">
          <div className="relative flex-1">
            <Search className="absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input className="pl-8" placeholder={t("Search services…")} value={q} onChange={(e) => setQ(e.target.value)} />
          </div>
          <select className={`${selectClass} sm:w-72`} value={business} onChange={(e) => setBusiness(e.target.value)} aria-label={t("Filter by business")}>
            <option value="">{t("All businesses")}</option>
            {(biz.data ?? []).map((b) => (
              <option key={b.id} value={b.id}>{b.businessName}</option>
            ))}
          </select>
        </div>
        <div className="mt-6">
          <Async q={services}>
            {() => (
              <div className="grid gap-6 sm:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4">
                {list.map((s) => (
                  <Link key={s.id} href={`/services/${s.id}`}>
                    <Card className="group h-full overflow-hidden pt-0 transition-transform hover:-translate-y-1">
                      <CoverPhoto photo={s.images?.[0]} className="aspect-[16/10] w-full transition-transform duration-500 group-hover:scale-[1.03]" />
                      <CardContent className="flex flex-1 flex-col">
                        <div className="text-sm text-muted-foreground">{s.businessName}</div>
                        <div className="mt-1 text-lg leading-snug font-semibold">{s.serviceName}</div>
                        <p className="mt-2 line-clamp-3 flex-1 text-[0.95rem] text-muted-foreground">{s.description}</p>
                        <div className="mt-4 flex items-center justify-between">
                          <span className="text-base font-semibold">{s.priceLabel}</span>
                          <Badge variant="secondary">{t(label(s.pricingType))}</Badge>
                        </div>
                      </CardContent>
                    </Card>
                  </Link>
                ))}
                {list.length === 0 && <p className="text-sm text-muted-foreground">{t("No services match.")}</p>}
              </div>
            )}
          </Async>
        </div>
      </main>
      <PublicFooter />
    </div>
  );
}
