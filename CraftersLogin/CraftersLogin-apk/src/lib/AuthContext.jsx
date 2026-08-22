import { createContext, useContext, useEffect, useState } from "react";
import { DEMO_PUBLIC_SETTINGS, DEMO_USER } from "@/lib/demoData";
import { pref } from "@/lib/preferences";

const AuthContext = createContext(null);
const DEMO_USER_KEY = "cl_demo_user";

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(() => pref.getJSON(DEMO_USER_KEY, DEMO_USER));
  const [isAuthenticated, setIsAuthenticated] = useState(true);
  const [isLoadingAuth, setIsLoadingAuth] = useState(false);
  const [isLoadingPublicSettings, setIsLoadingPublicSettings] = useState(false);
  const [authError, setAuthError] = useState(null);
  const [authChecked, setAuthChecked] = useState(true);
  const [appPublicSettings] = useState(DEMO_PUBLIC_SETTINGS);

  useEffect(() => {
    pref.setJSON(DEMO_USER_KEY, user || DEMO_USER);
  }, [user]);

  const checkUserAuth = async () => {
    setUser(DEMO_USER);
    setIsAuthenticated(true);
    setAuthError(null);
    setAuthChecked(true);
    return DEMO_USER;
  };

  const checkAppState = async () => checkUserAuth();

  const logout = () => {
    // Demo mode keeps the local admin profile available and never redirects.
    setUser(DEMO_USER);
    setIsAuthenticated(true);
    setAuthError(null);
  };

  const navigateToLogin = () => {
    // Authentication is intentionally disabled in the local demo.
  };

  return (
    <AuthContext.Provider value={{
      user,
      isAuthenticated,
      isLoadingAuth,
      isLoadingPublicSettings,
      authError,
      appPublicSettings,
      authChecked,
      logout,
      navigateToLogin,
      checkUserAuth,
      checkAppState,
    }}>
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used within an AuthProvider");
  return context;
};
