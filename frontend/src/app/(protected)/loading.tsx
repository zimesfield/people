import { Skeleton } from "@/components/ui/skeleton";
import { RouteState } from "@/components/states/route-state";
export default function Loading() {
  return (
    <RouteState title="Loading" role="status">
      <Skeleton className="h-4 w-32" />
    </RouteState>
  );
}
