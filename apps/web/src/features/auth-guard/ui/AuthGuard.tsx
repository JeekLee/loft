import { Navigate, Outlet } from "react-router";

import { useViewer } from "@/entities/viewer";
import { useTranslation } from "@/shared/lib/i18n";

import { type GuardAccess, guardRedirect } from "../model/guard";

type AuthGuardProps = {
  access: GuardAccess;
};

/** Layout route: renders the child route when the viewer may see it, otherwise redirects (see `guardRedirect`). */
export function AuthGuard({ access }: AuthGuardProps) {
  const { t } = useTranslation();
  const { data: viewer, isError } = useViewer();

  if (viewer === undefined) {
    return isError ? (
      <p role="alert" className="p-6 text-text-muted">
        {t("authGuard.loadFailed")}
      </p>
    ) : null;
  }

  const redirect = guardRedirect(access, viewer);
  return redirect === null ? <Outlet /> : <Navigate to={redirect} replace />;
}
