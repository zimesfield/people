import { notFound } from "next/navigation";
import Preview from "../../../fixtures/preview";
export default async function Page({
  params,
}: {
  params: Promise<{ view?: string[] }>;
}) {
  const { view = [] } = await params;
  if (
    view.length > 1 ||
    (view[0] && !["people", "employment", "select-tenant"].includes(view[0]))
  )
    notFound();
  return <Preview />;
}
