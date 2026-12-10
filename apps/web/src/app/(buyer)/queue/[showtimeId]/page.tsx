import { WaitingRoom } from "../../../../features/queue/waiting-room";

export default async function QueuePage({ params }: { params: Promise<{ showtimeId: string }> }) {
  const { showtimeId } = await params;
  return <WaitingRoom key={showtimeId} showtimeId={showtimeId} />;
}
