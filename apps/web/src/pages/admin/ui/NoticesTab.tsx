import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useEffect, useId, useRef, useState } from "react";

import {
  type AdminNotice,
  adminNoticeApi,
  adminNoticeErrorKey,
  adminNoticeKey,
  adminNoticesQuery,
  type NoticeRequest,
} from "@/entities/admin-notice";
import {
  NOTICE_BODY_MAX,
  NOTICE_TITLE_MAX,
  normalizeNoticeBody,
  normalizeNoticeTitle,
  noticeLength,
  validNoticeText,
} from "@/shared/lib/bulletin";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

import { Flash, useFlash } from "./Flash";
import { ListState } from "./ListState";

const formatNoticeDate = (date: string) =>
  new Intl.DateTimeFormat("ko-KR", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date(date));

export function NoticesTab() {
  const { t } = useTranslation();
  const query = useQuery(adminNoticesQuery());
  const client = useQueryClient();
  const [editing, setEditing] = useState<AdminNotice | "new" | null>(null);
  const [deleting, setDeleting] = useState<AdminNotice | null>(null);
  const [flash, setFlash] = useFlash();
  const createRef = useRef<HTMLButtonElement>(null);
  const wasEditing = useRef(false);
  useEffect(() => {
    if (editing === null && wasEditing.current) createRef.current?.focus();
    wasEditing.current = editing !== null;
  }, [editing]);
  const refresh = () => void client.invalidateQueries({ queryKey: adminNoticeKey });
  const remove = useMutation({
    mutationFn: (id: string) => adminNoticeApi.remove(id),
    onSuccess: () => {
      setDeleting(null);
      setFlash({ tone: "done", text: t("admin.notices.deleted") });
      refresh();
    },
    onError: refresh,
  });
  const onSaved = () => {
    setEditing(null);
    setFlash({ tone: "done", text: t("admin.notices.saved") });
    refresh();
  };
  if (editing !== null)
    return (
      <NoticeForm notice={editing === "new" ? null : editing} onCancel={() => setEditing(null)} onSaved={onSaved} />
    );
  return (
    <section className="flex min-w-0 flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="font-sans font-semibold text-xl text-text">{t("admin.notices.title")}</h2>
        <button
          ref={createRef}
          type="button"
          className={`${buttonClass("primary")} min-h-11`}
          onClick={() => {
            setFlash(null);
            setEditing("new");
          }}
        >
          {t("admin.notices.create")}
        </button>
      </div>
      <Flash message={flash} />
      {query.isError ? (
        <p role="alert" className="text-sm text-danger">
          {t(adminNoticeErrorKey(query.error))}
        </p>
      ) : null}
      {!query.isError || query.data !== undefined ? (
        <ListState data={query.data} isError={query.isError} empty={t("admin.notices.empty")}>
          {(notices) => (
            <ul className="flex min-w-0 flex-col divide-y divide-border">
              {notices.map((notice) => (
                <li key={notice.id} className="flex min-w-0 flex-col gap-2 px-2 py-4 first:border-l-2 first:border-l-primary first:bg-surface-raised">
                  <span className="flex items-center gap-1 text-sm text-warm">
                    {notice.pinned ? (
                      <svg
                        aria-hidden="true"
                        width="14"
                        height="14"
                        viewBox="0 0 24 24"
                        fill="none"
                        stroke="currentColor"
                        strokeWidth="2"
                      >
                        <path d="m16 3 5 5-4 2-3 5-5-5 5-3zM9 15l-6 6" />
                      </svg>
                    ) : null}
                    {t(notice.pinned ? "admin.notices.pinned" : "admin.notices.title")}
                  </span>
                  <h3 className="break-words font-semibold text-text">{notice.title}</h3>
                  <p className="whitespace-pre-line break-words text-sm text-text-muted">{notice.body}</p>
                  <div className="flex flex-wrap items-center gap-3">
                    <div className="mr-auto flex min-w-0 flex-wrap gap-x-3 text-sm text-text-muted">
                      <time dateTime={notice.createdAt}>{formatNoticeDate(notice.createdAt)}</time>
                      <span className="break-words">
                        {notice.author ? `${notice.author.name}#${notice.author.tag}` : t("admin.deletedUser")}
                      </span>
                    </div>
                    <button
                      type="button"
                      className={`${buttonClass("secondary")} min-h-11`}
                      onClick={() => {
                        setFlash(null);
                        setEditing(notice);
                      }}
                    >
                      {t("admin.notices.edit")}
                    </button>
                    <button
                      type="button"
                      className={`${buttonClass("danger")} min-h-11`}
                      onClick={() => {
                        remove.reset();
                        setDeleting(notice);
                      }}
                    >
                      {t("admin.notices.delete")}
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </ListState>
      ) : null}
      {deleting ? (
        <Modal
          hideCloseButton
          title={t("admin.notices.deleteTitle")}
          onClose={() => {
            if (!remove.isPending) setDeleting(null);
          }}
        >
          <p className="break-words text-sm text-text-muted">
            {t("admin.notices.deleteBody", { title: deleting.title })}
          </p>
          {remove.isError ? (
            <p role="alert" className="text-sm text-danger">
              {t(adminNoticeErrorKey(remove.error))}
            </p>
          ) : null}
          <div className="flex flex-wrap justify-end gap-3">
            <button
              type="button"
              disabled={remove.isPending}
              className={`${buttonClass("secondary")} min-h-11`}
              onClick={() => setDeleting(null)}
            >
              {t("admin.notices.cancel")}
            </button>
            <button
              type="button"
              disabled={remove.isPending}
              className={`${buttonClass("dangerSolid")} min-h-11`}
              onClick={() => remove.mutate(deleting.id)}
            >
              {t(remove.isPending ? "admin.notices.deleting" : "admin.notices.confirmDelete")}
            </button>
          </div>
        </Modal>
      ) : null}
    </section>
  );
}

function NoticeForm({
  notice,
  onCancel,
  onSaved,
}: {
  notice: AdminNotice | null;
  onCancel: () => void;
  onSaved: () => void;
}) {
  const { t } = useTranslation();
  const base = useId();
  const titleRef = useRef<HTMLInputElement>(null);
  const bodyRef = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    titleRef.current?.focus();
  }, []);
  const [title, setTitle] = useState(notice?.title ?? "");
  const [body, setBody] = useState(notice?.body ?? "");
  const [pinned, setPinned] = useState(notice?.pinned ?? true);
  const [touched, setTouched] = useState(false);
  const value = {
    title: normalizeNoticeTitle(title),
    body: normalizeNoticeBody(body),
    pinned,
  };
  const titleInvalid = !validNoticeText(value.title, NOTICE_TITLE_MAX);
  const bodyInvalid = !validNoticeText(value.body, NOTICE_BODY_MAX);
  const save = useMutation({
    mutationFn: (data: NoticeRequest) => (notice ? adminNoticeApi.edit(notice.id, data) : adminNoticeApi.create(data)),
    onSuccess: onSaved,
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (titleInvalid) titleRef.current?.focus();
    else if (bodyInvalid) bodyRef.current?.focus();
    else if (!save.isPending) save.mutate(value);
  };
  const inputClass =
    "w-full min-w-0 rounded-lg border border-border bg-bg px-4 py-3 text-base text-text focus-visible:outline-primary";
  return (
    <section className="flex min-w-0 flex-col gap-6">
      <h2 className="font-sans font-semibold text-xl text-text">{t(notice ? "admin.notices.editTitle" : "admin.notices.create")}</h2>
      <form noValidate onSubmit={submit} className="flex min-w-0 flex-col gap-6">
        <div className="flex flex-col gap-2">
          <div className="flex items-baseline justify-between gap-2">
            <label htmlFor={`${base}-title`} className="font-semibold text-text">
              {t("admin.notices.titleLabel")}
            </label>
            <span id={`${base}-title-count`} className="text-sm text-text-muted">
              {t("admin.notices.counter", {
                count: noticeLength(value.title),
                max: NOTICE_TITLE_MAX,
              })}
            </span>
          </div>
          <input
            disabled={save.isPending}
            ref={titleRef}
            id={`${base}-title`}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            aria-required="true"
            aria-invalid={touched && titleInvalid}
            aria-describedby={`${base}-title-count ${base}-title-error`}
            className={inputClass}
          />
          <p id={`${base}-title-error`} aria-live="polite" className="text-sm text-danger">
            {touched && titleInvalid ? t("admin.notices.error.title") : null}
          </p>
        </div>
        <div className="flex flex-col gap-2">
          <div className="flex items-baseline justify-between gap-2">
            <label htmlFor={`${base}-body`} className="font-semibold text-text">
              {t("admin.notices.bodyLabel")}
            </label>
            <span id={`${base}-body-count`} className="text-sm text-text-muted">
              {t("admin.notices.counter", {
                count: noticeLength(value.body),
                max: NOTICE_BODY_MAX,
              })}
            </span>
          </div>
          <textarea
            disabled={save.isPending}
            ref={bodyRef}
            id={`${base}-body`}
            rows={5}
            value={body}
            onChange={(e) => setBody(e.target.value)}
            aria-required="true"
            aria-invalid={touched && bodyInvalid}
            aria-describedby={`${base}-body-count ${base}-body-error ${base}-hint`}
            className={`${inputClass} resize-y`}
          />
          <p id={`${base}-body-error`} aria-live="polite" className="text-sm text-danger">
            {touched && bodyInvalid ? t("admin.notices.error.body") : null}
          </p>
        </div>
        <label className="flex min-h-11 cursor-pointer items-center gap-3 text-text">
          <input
            disabled={save.isPending}
            type="checkbox"
            checked={pinned}
            onChange={(e) => setPinned(e.target.checked)}
            className="size-5 accent-primary"
          />
          {t("admin.notices.pinLabel")}
        </label>
        <p id={`${base}-hint`} className="text-sm text-text-muted">
          {t("admin.notices.hint")}
        </p>
        {save.isError ? (
          <p role="alert" className="text-sm text-danger">
            {t(adminNoticeErrorKey(save.error))}
          </p>
        ) : null}
        <div className="flex flex-wrap gap-3">
          <button
            type="button"
            disabled={save.isPending}
            className={`${buttonClass("secondary")} min-h-11`}
            onClick={onCancel}
          >
            {t("admin.notices.cancel")}
          </button>
          <button type="submit" disabled={save.isPending} className={`${buttonClass("primary")} min-h-11`}>
            {t(save.isPending ? "admin.notices.saving" : "admin.notices.save")}
          </button>
        </div>
      </form>
    </section>
  );
}
