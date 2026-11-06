import type { ViewerNickname } from "../model/viewer";

type DisplayNameProps = {
  nickname: ViewerNickname;
  /** `plain`: inline text. `chip`: on its own raised box. */
  variant?: "plain" | "chip";
  size?: "md" | "lg";
};

/**
 * The full `이름#1234` in the UI body font (Pretendard), the `#1234` in primary. Its text is
 * exactly `display`. Product rule (user, 2026-11-04): the full display name appears only on the
 * home corner, settings (and onboarding's confirmation), and later the profile; map name tags
 * and people lists show the name only.
 */
export function DisplayName({ nickname, variant = "plain", size = "md" }: DisplayNameProps) {
  const tagStart = nickname.display.lastIndexOf("#");
  const name = tagStart === -1 ? nickname.display : nickname.display.slice(0, tagStart);
  const tag = tagStart === -1 ? "" : nickname.display.slice(tagStart);
  const box =
    variant === "chip" ? `rounded border border-border bg-surface-raised ${size === "lg" ? "px-4 py-2" : "px-2 py-0.5"}` : "";

  return (
    <span
      data-display-name
      className={`inline-flex items-baseline font-sans font-medium ${size === "lg" ? "text-tag-lg" : "text-tag"} ${box}`}
    >
      <span className="text-text">{name}</span>
      <span className="text-primary">{tag}</span>
    </span>
  );
}
