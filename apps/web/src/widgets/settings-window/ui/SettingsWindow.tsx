import { useQueryClient } from "@tanstack/react-query";
import { type ReactNode, useState } from "react";
import { Link } from "react-router";

import { DisplayName, isOnboarded, setViewer, useViewer, type Viewer } from "@/entities/viewer";
import { DeleteAccountButton } from "@/features/delete-account";
import { useSettingsWindow, type SettingsTab } from "@/features/game-shell";
import { LogoutButton } from "@/features/logout";
import { NicknameForm } from "@/features/nickname-form";
import { CalibrationSettingsRow } from "@/features/perform-calibration";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { usePhoneLayout } from "@/shared/lib/media";
import { useTranslation } from "@/shared/lib/i18n";
import { tokens, phoneLayoutQuery, wideLayoutQuery } from "@/shared/ui/tokens";
import { GameWindow } from "@/shared/ui/window";

import { FriendSettingsSection } from "./FriendSettingsSection";
import { NotificationSettingsSection } from "./NotificationSettingsSection";
import { BlockListSection } from "./BlockListSection";
import { MicSection } from "./MicSection";

const friendTabStyles = `
@media ${phoneLayoutQuery} {
  .game-window:has(.settings-window-content) .game-window-tabs button {
    flex: 1 0 auto;
    white-space: nowrap;
  }
}`;

const compactStyles = `
.settings-window-content :is(button, input, select, textarea, a[href]) {
  min-height: ${tokens.target.windowControl};
}
.settings-window-content :is(button, a[href]) {
  min-width: ${tokens.target.windowControl};
}
@media not all and ${wideLayoutQuery} {
  .game-window:has(.settings-window-content) .game-window-content {
    padding: ${tokens.spacing[3]};
  }
  .settings-window-content > section,
  .settings-window-content > div > section {
    padding-inline: ${tokens.spacing[2]};
  }
  .settings-window-content form div:has(> input) {
    flex-direction: column;
    align-items: stretch;
  }
  .settings-window-content form div:has(> input) > input {
    flex: none;
  }
}`;

function Section({ title, children, danger = false, hideHeading = false }: { title: string; children: ReactNode; danger?: boolean; hideHeading?: boolean }) {
  return <section aria-label={title} className={`flex min-w-0 flex-col gap-4 border-l p-3 sm:p-5 ${danger ? "border-danger" : "border-border"}`}>
    {!hideHeading ? <h4 className="text-base font-semibold text-text">{title}</h4> : null}
    {children}
  </section>;
}

export function SettingsWindow({ onClose, onTabChange, historyOwner, showStudioMovedHint = false }: {
  showStudioMovedHint?: boolean;
  historyOwner?: "overlay" | "route";
  onClose?: () => void;
  onTabChange?: (tab: SettingsTab) => void;
}) {
  const { t } = useTranslation();
  const shell = useSettingsWindow();
  const phone = usePhoneLayout() !== "desktop";
  const { data: viewer } = useViewer();
  const queryClient = useQueryClient();
  const [renamedTo, setRenamedTo] = useState<string | null>(null);
  if (!shell.open || !isOnboarded(viewer)) return null;
  const renamed = (next: Viewer) => {
    setViewer(queryClient, next);
    setRenamedTo(next.nickname?.display ?? null);
  };
  const tabs = (["profile", "friends", ...(features.perform ? ["notifications" as const] : []), "blocks", ...(features.perform ? ["perform" as const] : []), "account"] as const).map((id) => ({ id, label: t(phone ? `settingsWindow.phone.${id}` : `settingsWindow.${id}`) }));
  return <GameWindow
    historyOwner={historyOwner}
    title={t("settingsWindow.title")}
    kicker={t("settingsWindow.kicker")}
    footer={
      <div className="flex flex-wrap justify-between gap-3 text-xs text-text-muted">
        <span>{t("settingsWindow.saveHint")}</span>
        <span>{t("settingsWindow.closeHint")}</span>
      </div>
    }
    tabs={tabs}
    activeTab={shell.tab}
    onTabChange={(id) => {
      const tab = tabs.find((item) => item.id === id)?.id;
      if (tab) (onTabChange ?? shell.openSettings)(tab);
    }} onClose={onClose ?? shell.closeSettings}>
    <div className="settings-window-content flex min-w-0 flex-col gap-6">
      <style>{compactStyles}</style>
      {<style>{friendTabStyles}</style>}
      {showStudioMovedHint ? <p role="status" className="border-l border-primary bg-bg p-3 text-sm text-text-muted">{t("settingsWindow.studioMoved")}</p> : null}
      {shell.tab === "profile" ? <div className="grid min-w-0 grid-cols-1 gap-6 lg:grid-cols-2">
        <Section title={t("settings.nickname.heading")}>
          <div className="flex flex-wrap items-center gap-3">
            <span className="text-sm text-text-muted">{t("settings.nickname.current")}</span>
            <DisplayName nickname={viewer.nickname} variant="chip" />
          </div>
          <NicknameForm initialName={viewer.nickname.name} label={t("settings.nickname.newName")}
            submitLabel={t("settings.nickname.submit")} onSaved={renamed} />
          <p role="status" className="text-sm text-live">{renamedTo !== null ? t("settings.nickname.renamed", { display: renamedTo }) : null}</p>
        </Section>
        {features.voice ? <Section title={t("settings.mic.heading")}><MicSection calibration={false} /></Section> : null}
      </div> : null}
      {shell.tab === "friends" ? <FriendSettingsSection /> : null}
      {shell.tab === "notifications" && features.perform ? <NotificationSettingsSection /> : null}
      {shell.tab === "blocks" && features.voice ? <Section title={t("settings.blocks.heading")} hideHeading><BlockListSection /></Section> : null}
      {shell.tab === "perform" && features.perform ? <Section title={t("settingsWindow.calibration")}><CalibrationSettingsRow /></Section> : null}
      {shell.tab === "account" ? <>
        <Section title={t("settingsWindow.google")}>
          <p className="break-all text-sm text-text-muted">{t("settings.account.signedInAs", { email: viewer.email })}</p>
          <div><LogoutButton /></div>
          {viewer.role === "ADMIN" ? <Link to={routePaths.admin} className="flex min-h-10 items-center text-primary underline">{t("home.openAdmin")}</Link> : null}
        </Section>
        <Section title={t("settings.danger.heading")} danger>
          <p className="text-sm text-text-muted">{t("settings.danger.description")}</p>
          <div><DeleteAccountButton nickname={viewer.nickname} /></div>
        </Section>
      </> : null}
    </div>
  </GameWindow>;
}
