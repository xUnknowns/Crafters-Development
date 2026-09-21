import { createContext, useCallback, useContext, useEffect, useState } from "react";
import {
  getDeviceId,
  getWorkerState,
  pairWithWorker,
  subscribeWorker,
  disconnectWorker,
} from "@/lib/workerService";

const AuthContext = createContext(null);

const AUTH_USER = {
  id: "worker-admin",
  name: "CraftersLogin Administrator",
  role: "administrator",
};

export const AuthProvider = ({ children }) => {
  const [user, setUser] = useState(null);
  const [isAuthenticated, setIsAuthenticated] = useState(false);
  const [isLoadingAuth, setIsLoadingAuth] = useState(false);
  const [isLoadingPublicSettings] = useState(false);
  const [authError, setAuthError] = useState(null);
  const [authChecked, setAuthChecked] = useState(true);
  const [workerState, setWorkerState] = useState(() => getWorkerState());

  useEffect(() => subscribeWorker((nextState) => {
    setWorkerState(nextState);
    if (nextState.status === "connected") {
      setIsAuthenticated(true);
      setUser(AUTH_USER);
      setAuthError(null);
    } else if (nextState.status === "error" || nextState.status === "disconnected") {
      setIsAuthenticated(false);
      setUser(null);
      if (nextState.error) setAuthError({ type: "worker", message: nextState.error });
    }
  }), []);

  const authenticateWithCode = useCallback(async (code) => {
    setIsLoadingAuth(true);
    setAuthError(null);
    try {
      await pairWithWorker(code);
      return AUTH_USER;
    } catch (error) {
      const message = error instanceof Error ? error.message : "The pairing request could not be sent.";
      setIsAuthenticated(false);
      setUser(null);
      setAuthError({ type: "worker", message });
      throw error;
    } finally {
      setIsLoadingAuth(false);
    }
  }, []);

  const checkUserAuth = useCallback(async () => {
    const current = getWorkerState();
    const connected = current.status === "connected";
    setIsAuthenticated(connected);
    setUser(connected ? AUTH_USER : null);
    setAuthChecked(true);
    return connected ? AUTH_USER : null;
  }, []);

  const checkAppState = useCallback(async () => checkUserAuth(), [checkUserAuth]);

  const logout = useCallback(() => {
    disconnectWorker();
    setIsAuthenticated(false);
    setUser(null);
    setAuthError(null);
  }, []);

  const navigateToLogin = useCallback(() => {
    logout();
  }, [logout]);

  return (
    <AuthContext.Provider value={{
      user,
      deviceId: getDeviceId(),
      workerState,
      isAuthenticated,
      isLoadingAuth,
      isLoadingPublicSettings,
      authError,
      appPublicSettings: { appName: "CraftersLogin", authentication: "worker-pairing" },
      authChecked,
      logout,
      navigateToLogin,
      checkUserAuth,
      checkAppState,
      authenticateWithCode,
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
