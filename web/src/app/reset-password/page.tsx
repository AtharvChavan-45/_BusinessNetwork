"use client";

import Link from "next/link";
import { T } from "@/lib/i18n";
import { AuthForm, AuthLayout, queryParam } from "@/components/auth-card";
import { api } from "@/lib/api";

export default function ResetPasswordPage() {
  return (
    <AuthLayout>
      <AuthForm
        title="Choose a new password"
        submitLabel="Update password"
        fields={[{ name: "newPassword", label: "New password", type: "password", required: true, help: "8–72 characters, including letters and numbers." }]}
        onSubmit={async (v) => {
          const token = queryParam("token");
          if (!token) throw new Error("This reset link is missing its token. Request a new one.");
          await api.post("/api/auth/reset-password", { token, newPassword: v.newPassword });
          return (
            <>
              <p><T>Password updated. All other sessions were signed out.</T></p>
              <Link href="/login" className="underline"><T>Sign in</T></Link>
            </>
          );
        }}
      />
    </AuthLayout>
  );
}
