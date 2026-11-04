import type { ReactNode } from "react";

import { useTranslation } from "@/shared/lib/i18n";

type ListStateProps<T> = {
  /** `undefined` while loading or after a failed load. */
  data: T[] | undefined;
  isError: boolean;
  empty: string;
  children: (items: T[]) => ReactNode;
};

/** Loading, failed, empty, or the list. */
export function ListState<T>({ data, isError, empty, children }: ListStateProps<T>) {
  const { t } = useTranslation();
  if (data === undefined) {
    return isError ? (
      <p role="alert" className="text-sm text-danger">
        {t("admin.loadFailed")}
      </p>
    ) : (
      <p className="text-sm text-text-muted">{t("admin.loading")}</p>
    );
  }
  if (data.length === 0) return <p className="text-sm text-text-muted">{empty}</p>;
  return <>{children(data)}</>;
}
