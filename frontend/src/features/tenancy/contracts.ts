export type Directory = "people" | "employment";
export interface TenantSummary {
  id: string;
  name: string;
  directories: readonly Directory[];
}
export interface DirectoryRow {
  id: string;
  name: string;
  context: string;
  date?: string;
  endDate?: string;
  status: string;
}
export interface DirectorySource {
  list(
    tenantId: string,
    directory: Directory,
    signal: AbortSignal,
  ): Promise<readonly DirectoryRow[]>;
}
