"use client";

import { useState, type ReactNode } from "react";
import { Loader2 } from "lucide-react";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { ErrorBox, FieldInput, toPayload, type FieldDef } from "./kit";
import { errorMessage } from "@/lib/api";
import { ThemeToggle } from "./theme-toggle";
import { LanguageToggle } from "./language-toggle";
import { useT } from "@/lib/i18n";
import { Brand } from "./brand";

export function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="relative flex min-h-screen flex-col overflow-hidden">
      <div className="fbn-blob top-10 -left-20 size-96 bg-[#ffe4e1] dark:bg-coral" aria-hidden="true" />
      <div className="fbn-blob -right-16 bottom-10 size-96 bg-sage [animation-delay:-3s] dark:bg-[#4b6b52]" aria-hidden="true" />
      <div className="relative flex items-center justify-between p-4 sm:px-8">
        <Brand />
        <div className="flex items-center gap-2">
          <LanguageToggle />
          <ThemeToggle />
        </div>
      </div>
      <div className="relative flex flex-1 items-start justify-center p-4 sm:items-center">{children}</div>
    </div>
  );
}

/** A small self-contained form card used by the auth screens. */
export function AuthForm({
  title, description, fields, submitLabel, onSubmit, footer, success,
}: {
  title: string; description?: ReactNode; fields: FieldDef[]; submitLabel: string;
  onSubmit: (values: Record<string, unknown>) => Promise<ReactNode | void>; footer?: ReactNode; success?: ReactNode;
}) {
  const { t } = useT();
  const [values, setValues] = useState<Record<string, unknown>>(() => Object.fromEntries(fields.map((f) => [f.name, f.defaultValue ?? ""])));
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [done, setDone] = useState<ReactNode | null>(null);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErr(null);
    try {
      const r = await onSubmit(toPayload(fields, values));
      if (r || success) setDone(r || success);
    } catch (ex) {
      setErr(errorMessage(ex));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card className="w-full max-w-md rounded-[2rem] bg-card/90 backdrop-blur">
      <CardHeader>
        <CardTitle className="text-2xl font-semibold tracking-tight">{t(title)}</CardTitle>
        {description && <CardDescription>{typeof description === "string" ? t(description) : description}</CardDescription>}
      </CardHeader>
      <CardContent>
        {done ? (
          <div className="space-y-4 text-sm">{done}</div>
        ) : (
          <form onSubmit={submit} className="space-y-4">
            {fields.map((f) => (
              <FieldInput key={f.name} f={f} value={values[f.name]} onChange={(v) => setValues((s) => ({ ...s, [f.name]: v }))} />
            ))}
            {err && <ErrorBox message={err} />}
            <Button type="submit" className="w-full" disabled={busy}>
              {busy && <Loader2 className="animate-spin" />}
              {t(submitLabel)}
            </Button>
          </form>
        )}
        {footer && <div className="mt-4 text-center text-sm text-muted-foreground">{footer}</div>}
      </CardContent>
    </Card>
  );
}

export function queryParam(name: string) {
  return typeof window === "undefined" ? null : new URLSearchParams(window.location.search).get(name);
}
