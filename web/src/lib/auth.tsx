"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { api, tokens } from "./api";

export type Role = "SUPER_ADMIN" | "ADMIN" | "ACCOUNTANT" | "SHAREHOLDER" | "WORKER" | "CUSTOMER";
export const ROLE_ORDER: Role[] = ["SUPER_ADMIN", "ADMIN", "ACCOUNTANT", "SHAREHOLDER", "WORKER", "CUSTOMER"];
export const ROLE_LABEL: Record<Role, string> = {
  SUPER_ADMIN: "Super Admin",
  ADMIN: "Admin",
  ACCOUNTANT: "Accountant",
  SHAREHOLDER: "Shareholder",
  WORKER: "Worker",
  CUSTOMER: "Customer",
};

export type User = {
  id: string;
  fullName: string;
  email: string;
  phone?: string;
  status: string;
  roles: Role[];
  lastLoginAt?: string;
  createdAt?: string;
};

type AuthState = {
  user: User | null;
  loading: boolean;
  activeRole: Role | null;
  setActiveRole: (r: Role) => void;
  login: (email: string, password: string) => Promise<User>;
  logout: () => Promise<void>;
  refreshUser: () => Promise<void>;
  hasRole: (...r: Role[]) => boolean;
};

const AuthContext = createContext<AuthState | null>(null);
const ROLE_KEY = "fbn.activeRole";

function pickRole(user: User, preferred: string | null): Role {
  const sorted = ROLE_ORDER.filter((r) => user.roles.includes(r));
  return preferred && sorted.includes(preferred as Role) ? (preferred as Role) : sorted[0];
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [loading, setLoading] = useState(true);
  const [activeRole, setActive] = useState<Role | null>(null);

  const adopt = useCallback((u: User | null) => {
    setUser(u);
    setActive(u ? pickRole(u, window.localStorage.getItem(ROLE_KEY)) : null);
  }, []);

  const refreshUser = useCallback(async () => {
    if (!tokens.access && !tokens.refresh) {
      adopt(null);
      return;
    }
    try {
      const { data } = await api.get<User>("/api/auth/me");
      adopt(data);
    } catch {
      adopt(null);
    }
  }, [adopt]);

  useEffect(() => {
    // Restore the session once on mount from stored tokens.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    refreshUser().finally(() => setLoading(false));
    const onLogout = () => {
      tokens.clear();
      adopt(null);
    };
    window.addEventListener("fbn:logout", onLogout);
    return () => window.removeEventListener("fbn:logout", onLogout);
  }, [refreshUser, adopt]);

  const login = useCallback(
    async (email: string, password: string) => {
      const { data } = await api.post("/api/auth/login", { email, password });
      tokens.set(data.accessToken, data.refreshToken);
      adopt(data.user as User);
      return data.user as User;
    },
    [adopt],
  );

  const logout = useCallback(async () => {
    try {
      if (tokens.refresh) await api.post("/api/auth/logout", { refreshToken: tokens.refresh });
    } catch {
      /* logging out locally regardless */
    }
    tokens.clear();
    adopt(null);
  }, [adopt]);

  const setActiveRole = useCallback((r: Role) => {
    window.localStorage.setItem(ROLE_KEY, r);
    setActive(r);
  }, []);

  const value = useMemo<AuthState>(
    () => ({
      user,
      loading,
      activeRole,
      setActiveRole,
      login,
      logout,
      refreshUser,
      hasRole: (...r: Role[]) => !!user && r.some((x) => user.roles.includes(x)),
    }),
    [user, loading, activeRole, setActiveRole, login, logout, refreshUser],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}
