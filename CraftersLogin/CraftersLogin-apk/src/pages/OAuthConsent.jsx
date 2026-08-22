import { useNavigate } from "react-router-dom";
import { ShieldCheck } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function OAuthConsent() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={ShieldCheck} title="Local demo mode" subtitle="External authorization is disabled">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          This prototype does not connect to OAuth, MCP, Base44, or any external API.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          Open dashboard
        </Button>
      </div>
    </AuthLayout>
  );
}
