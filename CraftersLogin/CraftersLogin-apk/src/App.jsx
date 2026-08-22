import { Toaster } from "@/components/ui/toaster";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClientInstance } from "@/lib/query-client";
import { BrowserRouter as Router, Route, Routes, Navigate } from "react-router-dom";
import PageNotFound from "./lib/PageNotFound";
import { AuthProvider } from "@/lib/AuthContext";
import ScrollToTop from "./components/ScrollToTop";
import MobileLayout from "@/components/MobileLayout";
import ThemeProvider from "@/components/ThemeProvider";
import SplashScreen from "@/components/SplashScreen";
import NetworkStatus from "@/components/NetworkStatus";
import ProtectedRoute from "@/components/ProtectedRoute";
import { useBackButton } from "@/hooks/useBackButton";
import Dashboard from "@/pages/Dashboard";
import Users from "@/pages/Users";
import PlayerDetail from "@/pages/PlayerDetail";
import Statistics from "@/pages/Statistics";
import SettingsPage from "@/pages/Settings";
import Login from "@/pages/Login";

const AppRoutes = () => {
  useBackButton();

  return (
    <Routes>
      {/* Public route — pairing screen */}
      <Route path="/login" element={<Login />} />

      {/* Protected routes — require worker connection */}
      <Route element={<ProtectedRoute unauthenticatedElement={<Navigate to="/login" replace />} />}>
        <Route element={<MobileLayout />}>
          <Route path="/" element={<Dashboard />} />
          <Route path="/usuarios" element={<Users />} />
          <Route path="/usuarios/:id" element={<PlayerDetail />} />
          <Route path="/estadisticas" element={<Statistics />} />
          <Route path="/ajustes" element={<SettingsPage />} />
        </Route>
      </Route>

      <Route path="*" element={<PageNotFound />} />
    </Routes>
  );
};

function App() {
  return (
    <ThemeProvider>
      <AuthProvider>
        <QueryClientProvider client={queryClientInstance}>
          <Router>
            <ScrollToTop />
            <SplashScreen />
            <AppRoutes />
          </Router>
          <NetworkStatus />
          <Toaster />
        </QueryClientProvider>
      </AuthProvider>
    </ThemeProvider>
  );
}

export default App;
