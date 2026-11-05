import { InventorySettingsAnchor } from "@/widgets/inventory-window";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";

import { DisplayName, isOnboarded, setViewer, useViewer, type Viewer } from "@/entities/viewer";
import { AvatarEditor } from "@/features/avatar-editor";
import { DeleteAccountButton } from "@/features/delete-account";
import { LogoutButton } from "@/features/logout";
import { MyUploadsManager } from "@/features/my-uploads";
import { NicknameForm } from "@/features/nickname-form";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { Wordmark } from "@/shared/ui/wordmark";

import { BlockListSection } from "./BlockListSection";
import { MicSection } from "./MicSection";
import { StudioSection } from "./StudioSection";

/**
 * Current `이름#1234`, rename, avatar, (voice on: 마이크, 차단 목록), (studios on: 작업실), (playback on: 내 업로드), logout and
 * account deletion.
 * Behind the member guard.
 */
export function SettingsPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const { data: viewer } = useViewer();
  const [renamedTo, setRenamedTo] = useState<string | null>(null);
  const [avatarSaved, setAvatarSaved] = useState(false);

  // The member guard renders this page only for an onboarded viewer.
  if (!isOnboarded(viewer)) return null;

  const renamed = (next: Viewer) => {
    setViewer(queryClient, next);
    setRenamedTo(next.nickname?.display ?? null);
  };

  return (
    <div className="flex min-h-full flex-col bg-bg">
      <header className="flex items-center justify-between gap-4 border-b border-border px-6 py-4">
        <Wordmark size="compact" as="span" />
        <Link to={routePaths.home} className="text-sm text-text-muted hover:text-text">
          {t("settings.backHome")}
        </Link>
      </header>
      {features.uiV2 ? <InventorySettingsAnchor /> : null}
      <main className="mx-auto flex w-full max-w-2xl flex-col gap-6 px-4 py-8 sm:px-6 sm:py-10">
        <h1 className="font-pixel text-xl text-text">{t("settings.title")}</h1>
        <div className="flex flex-col divide-y divide-border rounded-lg border border-border bg-surface">
          <section aria-labelledby="settings-nickname" className="flex flex-col gap-4 p-6">
            <h2 id="settings-nickname" className="text-base font-semibold text-text">
              {t("settings.nickname.heading")}
            </h2>
            <div className="flex items-center gap-3">
              <span className="text-sm text-text-muted">{t("settings.nickname.current")}</span>
              <DisplayName nickname={viewer.nickname} variant="chip" />
            </div>
            <NicknameForm
              initialName={viewer.nickname.name}
              label={t("settings.nickname.newName")}
              submitLabel={t("settings.nickname.submit")}
              onSaved={renamed}
            />
            <p role="status" className="text-sm text-live">
              {renamedTo !== null ? t("settings.nickname.renamed", { display: renamedTo }) : null}
            </p>
          </section>
          <section aria-labelledby="settings-avatar" className="flex flex-col gap-4 p-6">
            <h2 id="settings-avatar" className="text-base font-semibold text-text">
              {t("settings.avatar.heading")}
            </h2>
            {/* Keyed by the look: a newer look from a refetch (e.g. changed in another tab) restarts the editor. */}
            <AvatarEditor
              key={JSON.stringify(viewer.avatar)}
              initial={viewer.avatar}
              onChange={() => setAvatarSaved(false)}
              submitLabel={t("settings.avatar.submit")}
              onSaved={(next) => {
                setViewer(queryClient, next);
                setAvatarSaved(true);
              }}
            />
            <p role="status" className="text-sm text-live">
              {avatarSaved ? t("settings.avatar.saved") : null}
            </p>
          </section>
          {features.voice ? (
            <>
              <section aria-labelledby="settings-mic" className="flex flex-col gap-4 p-6">
                <h2 id="settings-mic" className="text-base font-semibold text-text">
                  {t("settings.mic.heading")}
                </h2>
                <MicSection />
              </section>
              <section aria-labelledby="settings-blocks" className="flex flex-col gap-4 p-6">
                <h2 id="settings-blocks" className="text-base font-semibold text-text">
                  {t("settings.blocks.heading")}
                </h2>
                <BlockListSection />
              </section>
            </>
          ) : null}
          {features.studios ? (
            <section aria-labelledby="settings-studio" className="flex flex-col gap-4 p-6">
              <h2 id="settings-studio" className="text-base font-semibold text-text">
                {t("settings.studio.heading")}
              </h2>
              <StudioSection />
            </section>
          ) : null}
          {features.playback ? (
            // `#my-uploads`: the 곡 추가 dialog's way here (MY_UPLOADS_PATH).
            <section id="my-uploads" aria-labelledby="settings-uploads" className="flex scroll-mt-4 flex-col gap-4 p-6">
              <h2 id="settings-uploads" className="text-base font-semibold text-text">
                {t("settings.uploads.heading")}
              </h2>
              <MyUploadsManager />
            </section>
          ) : null}
          <section aria-labelledby="settings-account" className="flex flex-col gap-4 p-6">
            <h2 id="settings-account" className="text-base font-semibold text-text">
              {t("settings.account.heading")}
            </h2>
            <p className="text-sm text-text-muted">{t("settings.account.signedInAs", { email: viewer.email })}</p>
            <LogoutButton />
          </section>
          <section aria-labelledby="settings-danger" className="flex flex-col gap-4 p-6">
            <h2 id="settings-danger" className="text-base font-semibold text-text">
              {t("settings.danger.heading")}
            </h2>
            <p className="text-sm text-text-muted">{t("settings.danger.description")}</p>
            <div>
              <DeleteAccountButton nickname={viewer.nickname} />
            </div>
          </section>
        </div>
      </main>
    </div>
  );
}
