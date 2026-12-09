"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { ImagePlaceholder } from "@ticketbox/ui/image-placeholder";
import Link from "next/link";
import { useRouter } from "next/navigation";
import type { Event, EventInput } from "./api";
import { useOrganizerProfile } from "./profile";
import { useOrganizer } from "./shell";
import { Showtimes } from "./showtimes";

const eventLabels = { draft: "Nháp", review: "Chờ duyệt", published: "Đã duyệt", cancelled: "Đã huỷ" };
const categories = ["Nhạc sống", "Kịch nói", "Hội thảo", "Thể thao", "Khác"];

function EventStatus({ status }: { status: Event["status"] }) {
  return <Badge variant={status === "published" ? "success" : status === "review" ? "warning" : "status"}>
    {eventLabels[status]}
  </Badge>;
}

function Cover({ event }: { event: Event }) {
  return event.coverUrl ? (
    // The storage endpoint is configured by the backend.
    // eslint-disable-next-line @next/next/no-img-element
    <img src={event.coverUrl} alt={`Ảnh bìa ${event.title}`} className="aspect-video w-full rounded-md object-cover" />
  ) : <ImagePlaceholder />;
}

function EventForm({ event, busy, error, save }: {
  event?: Event; busy: boolean; error?: Error | null; save: (input: EventInput) => void;
}) {
  return (
    <form className="grid gap-4" onSubmit={(submission) => {
      submission.preventDefault();
      const form = new FormData(submission.currentTarget);
      save({
        title: String(form.get("title")).trim(),
        category: String(form.get("category")),
        description: String(form.get("description")).trim(),
      });
    }}>
      <Field name="title" label="Tên sự kiện" defaultValue={event?.title} required maxLength={200} />
      <Field as="select" name="category" label="Danh mục" defaultValue={event?.category ?? ""} required>
        <option value="" disabled>Chọn danh mục</option>
        {event && !categories.includes(event.category) && <option>{event.category}</option>}
        {categories.map((category) => <option key={category}>{category}</option>)}
      </Field>
      <Field as="textarea" name="description" label="Mô tả" className="py-2" rows={5}
        defaultValue={event?.description} maxLength={10000} />
      {error && <p role="alert" className="text-danger">{error.message}</p>}
      <Button type="submit" className="w-fit" disabled={busy}>{busy ? "Đang lưu…" : "Lưu sự kiện"}</Button>
    </form>
  );
}

export function EventsPage() {
  const { api, key } = useOrganizer();
  const profile = useOrganizerProfile();
  const events = useQuery({ queryKey: [...key, "events"], queryFn: api.events });
  return (
    <div className="grid gap-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">Sự kiện của tôi</h1>
        {profile.data?.status === "approved" && <Button asChild><Link href="/org/events/new">+ Tạo sự kiện</Link></Button>}
      </div>
      {profile.isError && <p role="alert">{profile.error.message}</p>}
      {profile.data === null && <Card className="p-4">
        <Button asChild><Link href="/org/profile">Đăng ký ban tổ chức</Link></Button>
      </Card>}
      {profile.data?.status === "pending" && <p>Hồ sơ ban tổ chức đang chờ duyệt.</p>}
      {events.isPending ? <p role="status">Đang tải sự kiện…</p>
        : events.isError ? <p role="alert">{events.error.message}</p>
        : events.data.length === 0 ? <p>Chưa có sự kiện.</p>
        : <ul className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {events.data.map((event) => <li key={event.id}>
            <Link href={`/org/events/${event.id}`} className="block rounded-lg focus-visible:outline-primary">
              <Card className="grid gap-3 p-3">
                <Cover event={event} />
                <h2 className="break-words font-semibold">{event.title}</h2>
                <p>{event.reviewNote ? <Badge variant="error">Bị từ chối</Badge> : <EventStatus status={event.status} />}</p>
              </Card>
            </Link>
          </li>)}
        </ul>}
    </div>
  );
}

export function NewEventPage() {
  const { api, key } = useOrganizer();
  const profile = useOrganizerProfile();
  const router = useRouter();
  const cache = useQueryClient();
  const create = useMutation({
    mutationFn: api.createEvent,
    onSuccess: async (event) => {
      await cache.invalidateQueries({ queryKey: [...key, "events"] });
      router.replace(`/org/events/${event.id}`);
    },
  });

  return (
    <div className="grid max-w-2xl gap-4">
      <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">Tạo sự kiện</h1>
      <Card className="min-w-0 rounded-xl p-gutter-lg md:p-gutter-xl">
        {profile.isPending ? <p role="status">Đang tải hồ sơ…</p>
          : profile.isError ? <p role="alert">{profile.error.message}</p>
          : profile.data?.status === "approved" ? <EventForm save={create.mutate} busy={create.isPending} error={create.error} />
          : <p>Ban tổ chức cần được duyệt trước khi tạo sự kiện. <Link className="text-primary underline" href="/org/profile">Xem hồ sơ BTC</Link></p>}
      </Card>
    </div>
  );
}

export function EventPage({ id }: { id: string }) {
  const { api, key } = useOrganizer();
  const cache = useQueryClient();
  const router = useRouter();
  const queryKey = [...key, "event", id];
  const detail = useQuery({ queryKey, queryFn: () => api.event(id) });
  const profile = useOrganizerProfile();
  async function refresh(event: Event) {
    cache.setQueryData(queryKey, event);
    await cache.invalidateQueries({ queryKey: [...key, "events"] });
  }
  const save = useMutation({ mutationFn: (input: EventInput) => api.updateEvent(id, input), onSuccess: refresh });
  const cover = useMutation({ mutationFn: (file: File) => api.cover(id, file), onSuccess: refresh });
  const submit = useMutation({ mutationFn: () => api.submit(id), onSuccess: refresh });
  const remove = useMutation({
    mutationFn: () => api.deleteEvent(id),
    onSuccess: async () => {
      await cache.invalidateQueries({ queryKey: [...key, "events"] });
      router.replace("/org/events");
    },
  });
  if (detail.isPending) return <p role="status">Đang tải sự kiện…</p>;
  if (detail.isError) return <p role="alert">{detail.error.message}</p>;
  const event = detail.data;
  const editable = event.status === "draft" && profile.data?.status === "approved";
  const busy = save.isPending || cover.isPending || submit.isPending || remove.isPending;
  return (
    <div className="grid max-w-4xl gap-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="break-words text-headline-lg-mobile font-bold md:text-headline-lg">{event.title}</h1>
          {event.reviewNote ? <Badge variant="error">Bị từ chối · Nháp</Badge> : <EventStatus status={event.status} />}
        </div>
        {editable && <div className="flex flex-wrap gap-2">
          <Button variant="danger-outline" disabled={busy} onClick={() => {
            if (window.confirm("Xoá sự kiện nháp và các suất diễn của sự kiện này?")) remove.mutate();
          }}>Xoá sự kiện</Button>
          <Button disabled={busy} onClick={() => submit.mutate()}>Gửi duyệt</Button>
        </div>}
      </div>
      {profile.isError && <p role="alert">{profile.error.message}</p>}
      {event.reviewNote && <Card className="grid gap-2 p-5">
        <h2 className="font-semibold">Ghi chú từ chối của quản trị viên</h2>
        <p className="whitespace-pre-wrap break-words">{event.reviewNote}</p>
      </Card>}
      {(remove.error || submit.error) && <p role="alert" className="text-danger">{(remove.error || submit.error)?.message}</p>}
      <Card className="min-w-0 rounded-xl p-gutter-lg md:p-gutter-xl">
        {editable ? <EventForm event={event} save={save.mutate} busy={busy} error={save.error} />
          : <><p className="font-semibold">{event.category}</p><p className="whitespace-pre-wrap break-words">{event.description}</p></>}
      </Card>
      <Card className="grid gap-3 p-5">
        <h2 className="text-headline-sm font-semibold">Ảnh bìa</h2>
        <div className="max-w-sm"><Cover event={event} /></div>
        {editable && <form className="grid gap-3" onSubmit={(submission) => {
          submission.preventDefault();
          const form = submission.currentTarget;
          const file = new FormData(form).get("cover");
          if (file instanceof File) cover.mutate(file, { onSuccess: () => form.reset() });
        }}>
          <Field type="file" name="cover" label="JPEG, PNG hoặc WebP, tối đa 5 MB" accept="image/jpeg,image/png,image/webp" required />
          <Button variant="secondary" type="submit" className="w-fit" disabled={busy}>
            {cover.isPending ? "Đang tải ảnh…" : "Tải ảnh lên"}
          </Button>
          {cover.isError && <p role="alert" className="text-danger">{cover.error.message}</p>}
        </form>}
      </Card>
      <Showtimes eventId={id} editable={editable} status={event.status} />
    </div>
  );
}
