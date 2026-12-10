import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { api, setLogoutHandler, tokenStore } from "./api";

export type Role = "SUPER_ADMIN" | "ADMIN" | "ACCOUNTANT" | "SHAREHOLDER" | "WORKER" | "CUSTOMER";
export const ROLE_ORDER: Role[] = ["SUPER_ADMIN", "ADMIN", "ACCOUNTANT", "SHAREHOLDER", "WORKER", "CUSTOMER"];
export const ROLE_LABEL: Record<Role, string> = {
  SUPER_ADMIN: "Super Admin", ADMIN: "Admin", ACCOUNTANT: "Accountant", SHAREHOLDER: "Shareholder", WORKER: "Worker", CUSTOMER: "Customer",
};
export type User = { id: string; fullName: string; email: string; phone?: string; roles: Role[]; status: string };

type Ctx = {
  user: User | null;
  ready: boolean;
  role: Role | null;
  setRole: (r: Role) => void;
  login: (email: string, password: string) => Promise<void>;
  logout: () => Promise<void>;
  has: (...r: Role[]) => boolean;
};
const AuthContext = createContext<Ctx | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [ready, setReady] = useState(false);
  const [role, setRole] = useState<Role | null>(null);

  const adopt = useCallback((u: User | null) => {
    setUser(u);
    setRole(u ? ROLE_ORDER.find((r) => u.roles.includes(r)) ?? null : null);
  }, []);

  useEffect(() => {
    setLogoutHandler(() => adopt(null));
    (async () => {
      const t = await tokenStore.load();
      if (t.access || t.refresh) {
        try {
          adopt(await api.get<User>("/api/auth/me"));
        } catch {
          adopt(null);
        }
      }
      setReady(true);
    })();
  }, [adopt]);

  const login = useCallback(async (email: string, password: string) => {
    const data = await api.post<{ accessToken: string; refreshToken: string; user: User }>("/api/auth/login", { email, password });
    await tokenStore.save(data.accessToken, data.refreshToken);
    adopt(data.user);
  }, [adopt]);

  const logout = useCallback(async () => {
    const rt = await tokenStore.refresh();
    try {
      if (rt) await api.post("/api/auth/logout", { refreshToken: rt });
    } catch {
      /* local logout regardless */
    }
    await tokenStore.clear();
    adopt(null);
  }, [adopt]);

  const value = useMemo<Ctx>(() => ({
    user, ready, role, setRole, login, logout,
    has: (...r: Role[]) => !!user && r.some((x) => user.roles.includes(x)),
  }), [user, ready, role, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const c = useContext(AuthContext);
  if (!c) throw new Error("useAuth outside AuthProvider");
  return c;
}
