import { useState } from "react";

export type FlashMessage = { tone: "done" | "error"; text: string } | null;

export function useFlash() {
  return useState<FlashMessage>(null);
}

/** The result of the last action in a tab: a polite status, or an alert when it failed. */
export function Flash({ message }: { message: FlashMessage }) {
  if (message?.tone === "error") {
    return (
      <p role="alert" className="min-h-5 text-sm text-danger">
        {message.text}
      </p>
    );
  }
  return (
    <p role="status" className="min-h-5 text-sm text-live">
      {message?.text ?? null}
    </p>
  );
}
