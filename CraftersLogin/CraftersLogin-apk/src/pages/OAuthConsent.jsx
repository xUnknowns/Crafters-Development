import { useNavigate } from "react-router-dom";
import { ShieldCheck } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function OAuthConsent() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={ShieldCheck} title="Plugin authorization" subtitle="External account authorization is not used">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          This application uses the CraftersLogin plugin as the authority for server access. Enter a pairing code to continue.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          Open sign-in
        </Button>
      </div>
    </AuthLayout>
  );
}
