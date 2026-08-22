import { useNavigate } from "react-router-dom";
import { LogIn } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function Login() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={LogIn} title="Demo mode" subtitle="Authentication is disabled in this local prototype">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          This application is running with local fake data. No account or network connection is required.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          Open dashboard
        </Button>
      </div>
    </AuthLayout>
  );
}
