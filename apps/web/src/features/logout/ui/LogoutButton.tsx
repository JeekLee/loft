import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";

import { clearViewerSession } from "@/entities/viewer";
import { isApiError } from "@/shared/api/http";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import { logout } from "../api/logout";

/** Logs out, forgets every cached query and goes to `/login`. */
export function LogoutButton() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();

  const signedOut = () => {
    clearViewerSession(queryClient);
    void navigate(routePaths.login, { replace: true });
  };
  const mutation = useMutation({
    mutationFn: logout,
    onSuccess: signedOut,
    // A 401 means the session was already gone: the outcome the user asked for.
    onError: (error) => {
      if (isApiError(error, 401)) signedOut();
    },
  });

  return (
    <div className="flex flex-col items-start gap-2">
      <button
        type="button"
        onClick={() => mutation.mutate()}
        disabled={mutation.isPending}
        className={buttonClass("secondary")}
      >
        {mutation.isPending ? t("logout.pending") : t("logout.button")}
      </button>
      {mutation.isError && !isApiError(mutation.error, 401) ? (
        <p role="alert" className="text-sm text-danger">
          {t("logout.failed")}
        </p>
      ) : null}
    </div>
  );
}
