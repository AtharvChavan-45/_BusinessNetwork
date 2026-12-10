"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { AuthLayout } from "@/components/auth-card";
import { useQueryParam } from "@/hooks/use-client";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { api, errorMessage } from "@/lib/api";

export default function ActivatePage() {
  const token = useQueryParam("token");
  const [result, setResult] = useState<{ ok: boolean; msg: string } | null>(null);
  useEffect(() => {
    if (!token) return;
    api
      .post("/api/auth/activate", { token })
      .then(() => setResult({ ok: true, msg: "Your account is active. You can sign in now." }))
      .catch((e) => setResult({ ok: false, msg: errorMessage(e) }));
  }, [token]);
  const state = result ?? (token === null ? { ok: false, msg: "The activation link is missing its token." } : { ok: undefined, msg: "Activating your account…" });
  return (
    <AuthLayout>
      <Card className="w-full max-w-md">
        <CardHeader>
          <CardTitle>Account activation</CardTitle>
        </CardHeader>
        <CardContent className="space-y-3 text-sm">
          <p>{state.msg}</p>
          {state.ok !== undefined && <Link className="underline" href="/login">Go to sign in</Link>}
        </CardContent>
      </Card>
    </AuthLayout>
  );
}
