import React, { createContext, useContext, useEffect, useState } from "react";
import { pref } from "@/lib/preferences";

/** @type {import("react").Context<{theme: string, setTheme: (theme: string) => void}>} */
const ThemeContext = createContext({ theme: "system", setTheme: () => {} });
export const useTheme = () => useContext(ThemeContext);

export function applyTheme(theme) {
  const root = document.documentElement;
  root.classList.remove("light", "dark");
  
  if (theme === "system") {
    const systemTheme = window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
    root.classList.add(systemTheme);
  } else {
    root.classList.add(theme === "light" ? "light" : "dark");
  }
}

export default function ThemeProvider({ children }) {
  const [theme, setThemeState] = useState(() => pref.get("cl_theme", "system"));

  useEffect(() => {
    applyTheme(theme);
    pref.set("cl_theme", theme);

    if (theme === "system") {
      const mediaQuery = window.matchMedia("(prefers-color-scheme: dark)");
      const handleChange = () => applyTheme("system");
      
      mediaQuery.addEventListener("change", handleChange);
      return () => mediaQuery.removeEventListener("change", handleChange);
    }
  }, [theme]);

  return (
    <ThemeContext.Provider value={{ theme, setTheme: setThemeState }}>
      {children}
    </ThemeContext.Provider>
  );
}