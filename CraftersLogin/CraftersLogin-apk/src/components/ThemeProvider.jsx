import React, { createContext, useContext, useEffect, useState } from "react";
import { pref } from "@/lib/preferences";

/** @type {import("react").Context<{theme: string, setTheme: (theme: string) => void}>} */
const ThemeContext = createContext({ theme: "dark", setTheme: () => {} });
export const useTheme = () => useContext(ThemeContext);

export function applyTheme(theme) {
  const root = document.documentElement;
  root.classList.remove("light", "dark");
  root.classList.add(theme === "light" ? "light" : "dark");
}

export default function ThemeProvider({ children }) {
  const [theme, setThemeState] = useState(() => pref.get("cl_theme", "dark"));

  useEffect(() => {
    applyTheme(theme);
    pref.set("cl_theme", theme);
  }, [theme]);

  return (
    <ThemeContext.Provider value={{ theme, setTheme: setThemeState }}>
      {children}
    </ThemeContext.Provider>
  );
}