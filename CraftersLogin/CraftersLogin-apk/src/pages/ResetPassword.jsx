import { useNavigate } from "react-router-dom";
import { ArrowLeft, Lock } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function ResetPassword() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={Lock} title="Demo mode" subtitle="Password changes are disabled in this local prototype">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          The local demo has no external account service or password database.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          <ArrowLeft className="w-4 h-4 mr-2" /> Back to dashboard
        </Button>
      </div>
    </AuthLayout>
  );
}
