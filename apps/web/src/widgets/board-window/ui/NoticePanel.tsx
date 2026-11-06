import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { bulletinApi, type NoticeList, noticesQueryKey, orderNotices, setBoardUnread, useNotices } from "@/entities/bulletin";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { BoardPin } from "./icons";
import { buttonClass } from "@/shared/ui/button";

export function NoticePanel() {
  const { t } = useTranslation();
  const client = useQueryClient();
  const { data, isError } = useNotices();
  const seen = useRef(false);
  const [selectedId, select] = useState<string | null>(null);
  const [detail, showDetail] = useState(false);
  const phone = usePhoneLayout() !== "desktop";
  const heading = useRef<HTMLHeadingElement>(null);
  const listHeading = useRef<HTMLHeadingElement>(null);
  const restoreList = useRef(false);
  useEffect(() => {
    if (seen.current) return;
    seen.current = true;
    setBoardUnread(false);
    // Cancel a pre-opening fetch so its stale unread bit cannot undo this opening.
    void (async () => {
      await client.cancelQueries({ queryKey: noticesQueryKey });
      client.setQueryData<NoticeList>(noticesQueryKey, old => old ? { ...old, unread: false } : old);
      try { await bulletinApi.seen(); } catch { /* A subsequent fetch can restore the dot. */ }
      await client.invalidateQueries({ queryKey: noticesQueryKey });
    })();
  }, [client]);
  useEffect(() => {
    if (phone && detail) heading.current?.focus();
    else if (restoreList.current) { listHeading.current?.focus(); restoreList.current = false; }
  }, [phone, detail]);
  const notices = orderNotices(data?.notices ?? []);
  const selected = notices.find(n => n.id === selectedId) ?? notices[0];
  if (!data) return <p role={isError ? "alert" : "status"}>{t(isError ? "board.loadFailed" : "board.loading")}</p>;
  return <section className="flex min-w-0 flex-col gap-6">
    {!phone || !detail || !selected ? <>
      <h3 ref={listHeading} tabIndex={-1} className="font-sans font-semibold text-xl">{t("board.notices")}</h3>
      {notices.length ? <p className="text-sm text-text-muted">{t("board.noticeHint")}</p> : null}
    </> : null}
    {!notices.length ? <div className="py-20 text-center"><h4 className="text-base font-semibold">{t("board.emptyTitle")}</h4><p className="mt-3 text-text-muted">{t("board.emptyBody")}</p></div> :
      <div className="board-notices">
        {!phone || !detail ? <ul aria-label={t("board.notices")} className="flex min-w-0 flex-col">
          {notices.map(notice => <li key={notice.id}>
            <button type="button" aria-pressed={selected?.id === notice.id} onClick={() => { select(notice.id); showDetail(true); }} className="flex min-h-12 w-full flex-col gap-1 border-b border-border border-l-2 border-l-transparent px-2 py-4 text-left text-text hover:bg-surface-raised aria-pressed:border-l-primary aria-pressed:bg-surface-raised">
              <span className="flex items-center gap-1 text-sm text-warm">{notice.pinned ? <BoardPin /> : null}{t(notice.pinned ? "board.pinned" : "board.notice")}</span>
              <span className="break-words font-semibold">{notice.title}</span>
              <span className="flex w-full justify-between gap-3 text-sm text-text-muted"><time dateTime={notice.createdAt}>{date(notice.createdAt)}</time><span>{t("board.view")}</span></span>
            </button>
          </li>)}
        </ul> : null}
        {selected && (!phone || detail) ? <article className="board-notice-detail flex min-w-0 flex-col gap-4">
          {phone ? <button type="button" className={`${buttonClass("secondary")} self-start`} onClick={() => { restoreList.current = true; showDetail(false); }}>{t("board.back")}</button> : null}
          <h4 ref={heading} tabIndex={-1} className="break-words text-base font-semibold">{selected.title}</h4>
          <p className="text-sm text-text-muted">{selected.pinned ? t("board.pinned") : t("board.notice")} · <time dateTime={selected.createdAt}>{date(selected.createdAt)}</time></p>
          <p className="whitespace-pre-line break-words leading-loose">{selected.body}</p>
        </article> : null}
      </div>}
  </section>;
}
function date(value: string) { return new Intl.DateTimeFormat("ko-KR", { year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(value)).replaceAll(" ", "").replace(/\.$/u, ""); }
