import type {
  Directory,
  DirectoryRow,
  DirectorySource,
  TenantSummary,
} from "@/features/tenancy/contracts";

export const tenants: readonly TenantSummary[] = [
  {
    id: "fictional-copper",
    name: "Copperleaf Studio",
    directories: ["people", "employment"],
  },
  { id: "fictional-birch", name: "Birchway Workshop", directories: ["people"] },
];

const copper = [
  "Ari Copper",
  "Dara Pine",
  "Eli Brook",
  "Ira Moss",
  "Jules Reed",
  "Mika Vale",
];
function makeRows(directory: Directory): DirectoryRow[] {
  return copper.map((name, index) => ({
    id: `F1_FIXTURE_COPPER_${index}`,
    name,
    context:
      directory === "employment"
        ? "Copperleaf Studio Ltd"
        : `preview-${index}@example.invalid`,
    date: "2025-02-03",
    status:
      index === 5
        ? directory === "employment"
          ? "Ended"
          : "Inactive"
        : "Active",
  }));
}
export const source: DirectorySource = {
  async list(tenantId, directory, signal) {
    await new Promise((resolve) => setTimeout(resolve, 140));
    signal.throwIfAborted();
    return tenantId === "fictional-copper" ? makeRows(directory) : [];
  },
};
