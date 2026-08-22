import { useNavigate } from "react-router-dom";
import { UserPlus } from "lucide-react";
import AuthLayout from "@/components/AuthLayout";
import { Button } from "@/components/ui/button";

export default function Register() {
  const navigate = useNavigate();

  return (
    <AuthLayout icon={UserPlus} title="Demo mode" subtitle="Account creation is disabled in this local prototype">
      <div className="space-y-4 text-center">
        <p className="text-sm text-muted-foreground">
          The dashboard uses sample records stored on this device. No registration is required.
        </p>
        <Button className="w-full h-12 font-medium" onClick={() => navigate("/")}>
          Open dashboard
        </Button>
      </div>
    </AuthLayout>
  );
}
