import { ShowtimeDashboard } from "../../../../../../features/organizer/stats";

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <ShowtimeDashboard id={id} />;
}
