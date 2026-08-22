import { Toaster } from "@/components/ui/toaster";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClientInstance } from "@/lib/query-client";
import { BrowserRouter as Router, Route, Routes } from "react-router-dom";
import PageNotFound from "./lib/PageNotFound";
import { AuthProvider } from "@/lib/AuthContext";
import ScrollToTop from "./components/ScrollToTop";
import MobileLayout from "@/components/MobileLayout";
import ThemeProvider from "@/components/ThemeProvider";
import SplashScreen from "@/components/SplashScreen";
import NetworkStatus from "@/components/NetworkStatus";
import { useBackButton } from "@/hooks/useBackButton";
import { useEffect } from "react";
import { connectSavedWorker } from "@/lib/workerService";
import Dashboard from "@/pages/Dashboard";
import Users from "@/pages/Users";
import PlayerDetail from "@/pages/PlayerDetail";
import Statistics from "@/pages/Statistics";
import SettingsPage from "@/pages/Settings";

const LocalDemoApp = () => {
  useBackButton();

  return (
    <Routes>
      <Route element={<MobileLayout />}>
        <Route path="/" element={<Dashboard />} />
        <Route path="/usuarios" element={<Users />} />
        <Route path="/usuarios/:id" element={<PlayerDetail />} />
        <Route path="/estadisticas" element={<Statistics />} />
        <Route path="/ajustes" element={<SettingsPage />} />
      </Route>
      <Route path="*" element={<PageNotFound />} />
    </Routes>
  );
};

function App() {
  useEffect(() => {
    void connectSavedWorker();
  }, []);

  return (
    <ThemeProvider>
      <AuthProvider>
        <QueryClientProvider client={queryClientInstance}>
          <Router>
            <ScrollToTop />
            <SplashScreen />
            <LocalDemoApp />
          </Router>
          <NetworkStatus />
          <Toaster />
        </QueryClientProvider>
      </AuthProvider>
    </ThemeProvider>
  );
}

export default App;
