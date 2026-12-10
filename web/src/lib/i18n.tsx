"use client";

import { useCallback, useEffect, useSyncExternalStore } from "react";
import { MR } from "./i18n-mr";

/**
 * Tiny English / Marathi switch.
 *
 * The English sentence itself is the key: t("Services") returns "सेवा" in Marathi and "Services" in
 * English. Any text that has no Marathi entry yet simply stays in English, so the app never shows a blank.
 * Shared components (page headers, tables, form labels, navigation, status badges) call t() for you.
 * The choice is saved in localStorage ("fbn-lang") and mirrored into <html lang="…">.
 */
export type Lang = "en" | "mr";
const KEY = "fbn-lang";
const EVENT = "fbn-lang-change";

function read(): Lang {
  try {
    return localStorage.getItem(KEY) === "mr" ? "mr" : "en";
  } catch {
    return "en";
  }
}

function subscribe(cb: () => void) {
  const onStorage = (e: StorageEvent) => e.key === KEY && cb();
  window.addEventListener(EVENT, cb);
  window.addEventListener("storage", onStorage);
  return () => {
    window.removeEventListener(EVENT, cb);
    window.removeEventListener("storage", onStorage);
  };
}

/** Current language outside React (e.g. inside toast helpers). */
export function currentLang(): Lang {
  return typeof window === "undefined" ? "en" : read();
}

export function setLang(lang: Lang) {
  try {
    localStorage.setItem(KEY, lang);
  } catch {
    /* private mode: the switch still works for this page view */
  }
  window.dispatchEvent(new Event(EVENT));
}

export type Vars = Record<string, string | number>;

export function translate(lang: Lang, text: string, vars?: Vars) {
  let out = lang === "mr" ? (MR[text] ?? text) : text;
  if (vars) for (const [k, v] of Object.entries(vars)) out = out.replaceAll(`{${k}}`, String(v));
  return out;
}

export function useLang(): Lang {
  return useSyncExternalStore(subscribe, read, () => "en");
}

/** Returns t(), the current language and the locale to use for dates and numbers. */
export function useT() {
  const lang = useLang();
  const t = useCallback((text: string, vars?: Vars) => translate(lang, text, vars), [lang]);
  return { t, lang, locale: lang === "mr" ? "mr-IN" : "en-IN", setLang };
}

/** Keeps <html lang> in sync; mount once near the root. */
export function HtmlLang() {
  const lang = useLang();
  useEffect(() => {
    document.documentElement.lang = lang;
  }, [lang]);
  return null;
}

/** Inline helper for JSX where a hook is awkward: <T>Text</T>. */
export function T({ children, vars }: { children: string; vars?: Vars }) {
  const { t } = useT();
  return <>{t(children, vars)}</>;
}
