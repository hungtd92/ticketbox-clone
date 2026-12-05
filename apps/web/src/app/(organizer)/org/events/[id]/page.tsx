import { EventPage } from "../../../../../features/organizer/events";

export default async function Page({ params }: { params: Promise<{ id: string }> }) {
  return <EventPage id={(await params).id} />;
}
