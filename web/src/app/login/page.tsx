"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Loader2 } from "lucide-react";
import { AuthLayout, queryParam } from "@/components/auth-card";
import { ErrorBox } from "@/components/kit";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { errorMessage } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { useT } from "@/lib/i18n";

// Fictional demo accounts created by the backend's demo seeder (dev profile only).
const DEMO = [
  ["superadmin", "Super Admin"],
  ["admin", "Admin"],
  ["accountant", "Accountant"],
  ["f1", "Shareholder F1 (20%)"],
  ["f3", "Shareholder F3 + worker"],
  ["worker1", "Worker"],
  ["customer1", "Customer"],
];
// Hidden unless explicitly enabled (local development only). Never enable on the public site.
const SHOW_DEMO = process.env.NEXT_PUBLIC_SHOW_DEMO_LOGINS === "true";

function safeNext(raw: string | null) {
  // Only allow same-site relative paths to avoid open redirects.
  return raw && raw.startsWith("/") && !raw.startsWith("//") ? raw : "/app";
}

export default function LoginPage() {
  const { login, user } = useAuth();
  const { t } = useT();
  const router = useRouter();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  useEffect(() => {
    if (user) router.replace(safeNext(queryParam("next")));
  }, [user, router]);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErr(null);
    try {
      await login(email.trim(), password);
      router.replace(safeNext(queryParam("next")));
    } catch (ex) {
      setErr(errorMessage(ex));
    } finally {
      setBusy(false);
    }
  };

  return (
    <AuthLayout>
      <div className="w-full max-w-md space-y-4">
        <Card>
          <CardHeader>
            <CardTitle className="text-xl">{t("Sign in")}</CardTitle>
            <CardDescription>{t("One account can hold several roles; switch dashboards after signing in.")}</CardDescription>
          </CardHeader>
          <CardContent>
            <form onSubmit={submit} className="space-y-4">
              <div className="space-y-1.5">
                <Label htmlFor="email">{t("Email")}</Label>
                <Input id="email" type="email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required />
              </div>
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <Label htmlFor="password">{t("Password")}</Label>
                  <Link href="/forgot-password" className="text-xs text-muted-foreground underline-offset-4 hover:underline">
                    {t("Forgot password?")}
                  </Link>
                </div>
                <Input id="password" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
              </div>
              {err && <ErrorBox message={err} />}
              <Button type="submit" className="w-full" disabled={busy}>
                {busy && <Loader2 className="animate-spin" />} {t("Sign in")}
              </Button>
            </form>
            <p className="mt-4 text-center text-sm text-muted-foreground">
              {t("New customer?")} <Link href="/signup" className="underline">{t("Create an account")}</Link>
            </p>
          </CardContent>
        </Card>
        {SHOW_DEMO && (
          <Card size="sm">
            <CardContent>
              <div className="text-xs font-medium text-muted-foreground">{t("DEMO ACCOUNTS (fictional seed data) · password Demo@1234")}</div>
              <div className="mt-2 flex flex-wrap gap-1.5">
                {DEMO.map(([u, l]) => (
                  <Button
                    key={u}
                    size="xs"
                    variant="outline"
                    onClick={() => {
                      setEmail(`${u}@fbn-demo.local`);
                      setPassword("Demo@1234");
                    }}
                  >
                    {t(l)}
                  </Button>
                ))}
              </div>
            </CardContent>
          </Card>
        )}
      </div>
    </AuthLayout>
  );
}
