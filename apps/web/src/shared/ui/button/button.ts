export type ButtonVariant = "primary" | "secondary" | "danger" | "dangerSolid";

const base =
  "inline-flex items-center justify-center gap-2 rounded-lg px-5 py-2.5 text-sm font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-60";

const variants: Record<ButtonVariant, string> = {
  primary: "bg-primary text-primary-on hover:brightness-110",
  secondary: "border border-border bg-surface-raised text-text hover:border-primary",
  danger: "border border-danger text-danger hover:bg-danger hover:text-bg",
  /** The irreversible confirm action. */
  dangerSolid: "bg-danger text-bg hover:brightness-110",
};

/** Class names of the app's buttons (and links styled as buttons). */
export function buttonClass(variant: ButtonVariant): string {
  return `${base} ${variants[variant]}`;
}
