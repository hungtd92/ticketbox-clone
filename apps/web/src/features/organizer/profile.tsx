"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Field } from "@ticketbox/ui/field";
import { useOrganizer } from "./shell";

export function useOrganizerProfile() {
  const { api, key } = useOrganizer();
  return useQuery({ queryKey: [...key, "profile"], queryFn: api.profile });
}

export function ProfilePage() {
  const { api, key } = useOrganizer();
  const profile = useOrganizerProfile();
  const cache = useQueryClient();
  const register = useMutation({
    mutationFn: api.register,
    onSuccess: (result) => cache.setQueryData([...key, "profile"], result),
  });
  return (
    <div className="grid max-w-xl gap-4">
      <h1 className="text-headline-lg-mobile font-bold md:text-headline-lg">Hồ sơ BTC</h1>
      <Card className="grid min-w-0 gap-gutter-lg rounded-xl p-gutter-lg md:p-gutter-xl">
        {profile.isPending ? <p role="status">Đang tải hồ sơ…</p>
          : profile.isError ? <p role="alert">{profile.error.message}</p>
          : profile.data ? (
            <>
              <h2 className="font-semibold">{profile.data.name}</h2>
              <p>{profile.data.status === "approved" ? <Badge variant="success">Đã duyệt</Badge>
                : profile.data.status === "pending" ? <Badge variant="warning">Chờ duyệt</Badge>
                : <Badge variant="error">{profile.data.status === "rejected" ? "Bị từ chối" : "Tạm ngưng"}</Badge>}</p>
              {profile.data.reviewNote && <p className="whitespace-pre-wrap break-words">{profile.data.reviewNote}</p>}
            </>
          ) : (
            <form className="grid gap-4" onSubmit={(event) => {
              event.preventDefault();
              register.mutate(String(new FormData(event.currentTarget).get("name")).trim());
            }}>
              <h2 className="font-semibold">Đăng ký ban tổ chức</h2>
              <Field name="name" label="Tên ban tổ chức" required maxLength={200} />
              {register.isError && <p role="alert" className="text-danger">{register.error.message}</p>}
              <Button type="submit" className="w-fit" disabled={register.isPending}>
                {register.isPending ? "Đang đăng ký…" : "Đăng ký"}
              </Button>
            </form>
          )}
      </Card>
    </div>
  );
}
