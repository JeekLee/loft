import { t } from "@/shared/lib/i18n";

const KST = 9 * 3_600_000;
const day = (ms: number) => Math.floor((ms + KST) / 86_400_000);
/** "오후 6:40", "어제 오후 11:02", "11월 10일 오후 6:40" (mockup ⑤), on the KST calendar like the inbox times. */
export function messageTime(createdAt: string, now: () => number): string {
  const at = Date.parse(createdAt);
  const kst = new Date(at + KST);
  const hours = kst.getUTCHours();
  const clock = t(hours < 12 ? "message.time.am" : "message.time.pm", { hour: hours % 12 === 0 ? 12 : hours % 12, minute: String(kst.getUTCMinutes()).padStart(2, "0") });
  const days = day(now()) - day(at);
  if (days <= 0) return clock;
  if (days === 1) return t("message.time.yesterday", { time: clock });
  return t("message.time.date", { month: kst.getUTCMonth() + 1, day: kst.getUTCDate(), time: clock });
}
