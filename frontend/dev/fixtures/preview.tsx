"use client";
import { Workspace } from "@/components/shell/workspace";
import { source, tenants } from "./source";
export default function Preview() {
  return <Workspace source={source} tenants={tenants} prefix="/__dev" />;
}
