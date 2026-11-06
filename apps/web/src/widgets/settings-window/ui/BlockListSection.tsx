import { useState } from "react";

import { moderationErrorKey, useBlocks, useUnblockUser } from "@/entities/block";
import { useTranslation } from "@/shared/lib/i18n";

/**
 * Settings "차단 목록" (plan default): everyone I block as `이름#1234` (a deleted account by a placeholder), newest
 * first, each with 해제. Errors (429 "잠시 후 다시 시도해 주세요") show here, inline.
 */
export function BlockListSection() {
  const { t } = useTranslation();
  const { data, isError, refetch } = useBlocks();
  const unblock = useUnblockUser();
  const [problem, setProblem] = useState<ReturnType<typeof moderationErrorKey> | null>(null);

  if (data === undefined) {
    return isError ? (
      <div role="alert" className="flex flex-wrap items-center gap-3 text-sm text-danger">
        <p>{t("settings.blocks.loadFailed")}</p>
        <button
          type="button"
          onClick={() => void refetch()}
          className="min-h-10 rounded-lg border border-border px-4 text-text hover:border-primary"
        >
          {t("settings.blocks.retry")}
        </button>
      </div>
    ) : (
      <p className="text-sm text-text-muted">{t("settings.blocks.loading")}</p>
    );
  }

  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-text-muted">{t("settings.blocks.description")}</p>
      {problem !== null ? (
        <p role="alert" className="text-sm text-danger">
          {t(problem)}
        </p>
      ) : null}
      {data.length === 0 ? (
        <p className="rounded-lg border border-dashed border-border p-4 text-center text-sm text-text-muted">
          {t("settings.blocks.empty")}
        </p>
      ) : (
        <ul aria-label={t("settings.blocks.list")} className="flex flex-col divide-y divide-border rounded-lg border border-border bg-bg">
          {data.map((person) => {
            const display = person.name !== null && person.tag !== null ? `${person.name}#${person.tag}` : null;
            const pending = unblock.isPending && unblock.variables === person.userId;
            return (
              <li key={person.userId} className="flex items-center justify-between gap-3 py-1 pl-4 pr-1">
                <span data-blocked-name className="flex min-w-0 items-baseline truncate font-sans font-medium text-tag">
                  {display !== null ? (
                    <>
                      <span className="truncate text-text">{person.name}</span>
                      <span className="text-primary">{`#${person.tag}`}</span>
                    </>
                  ) : (
                    <span className="text-text-muted">{t("settings.blocks.deleted")}</span>
                  )}
                </span>
                <button
                  type="button"
                  disabled={pending}
                  aria-label={t("settings.blocks.unblockLabel", { display: display ?? t("settings.blocks.deleted") })}
                  onClick={() => {
                    setProblem(null);
                    unblock.mutate(person.userId, { onError: (error) => setProblem(moderationErrorKey(error)) });
                  }}
                  className="min-h-10 shrink-0 rounded-lg px-4 text-sm text-text-muted transition-colors hover:bg-surface-raised hover:text-text disabled:opacity-60"
                >
                  {t("settings.blocks.unblock")}
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
