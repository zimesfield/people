import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import Unavailable from "@/components/states/unavailable";
import IntegratedWorkspace, {
  type View,
} from "@/features/tenancy/integrated-workspace";
import { config, IntegrationError } from "@/server/config";
import { readSession, sessionCookie } from "@/server/session";

export default async function WorkspaceView({ view }: { view: View }) {
  if (!config()) return <Unavailable />;
  if (!(await cookies()).has(sessionCookie)) redirect("/login");
  try {
    await readSession();
  } catch (error) {
    if (error instanceof IntegrationError && error.code === "UNAUTHENTICATED")
      redirect("/session-expired");
    return <Unavailable />;
  }
  return <IntegratedWorkspace view={view} />;
}
