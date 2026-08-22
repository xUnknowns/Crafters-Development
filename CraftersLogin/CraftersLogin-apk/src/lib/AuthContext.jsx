import { createContext, useContext, useEffect, useState } from "react";
import { getWorkerConfig, subscribeWorker, connectSavedWorker } from "@/lib/workerService";
import { useNavigate } from "react-router-dom";
import { DEMO_USER, DEMO_PUBLIC_SETTINGS } from "@/lib/demoData";

const AuthContext = createContext(null);

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(DEMO_USER);
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [isLoadingAuth, setIsLoadingAuth] = useState(true);
  const [authError, setAuthError] = useState(null);
  const [authChecked, setAuthChecked] = useState(false);
  const [appPublicSettings] = useState(DEMO_PUBLIC_SETTINGS);

  useEffect(() => {
    // Attempt to connect using saved token
    const init = async () => {
      try {
        await connectSavedWorker();
      } catch (error) {
        console.error("Failed to connect saved worker", error);
      }
    };
    init();

    // Subscribe to worker state changes
    const unsubscribe = subscribeWorker((state) => {
      if (state.status === "connected") {
        setIsAuthenticated(true);
        setAuthError(null);
      } else if (state.status === "error") {
        setAuthError({ type: "worker_error", message: state.error });
      } else if (state.status === "disconnected") {
        setIsAuthenticated(false);
      }
      setIsLoadingAuth(state.status === "connecting" || state.status === "pairing");
      setAuthChecked(true);
    });

    return unsubscribe;
  }, []);

  const checkUserAuth = async () => {
    return user;
  };

  const checkAppState = async () => checkUserAuth();

  const logout = () => {
    setIsAuthenticated(false);
    setAuthError(null);
    window.location.href = "/login";
  };

  const navigateToLogin = () => {
    window.location.href = "/login";
  };

  return (
    <AuthContext.Provider value={{
      user,
      isAuthenticated,
      isLoadingAuth,
      isLoadingPublicSettings: false,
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
