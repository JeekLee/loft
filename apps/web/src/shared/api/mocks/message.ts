import { http, HttpResponse } from "msw";
import type { components } from "../http";

type Receive = components["schemas"]["MessageSettings"]["receive"];
const receives: readonly Receive[] = ["EVERYONE", "FRIENDS", "NOBODY"];

/** `GET|PUT /api/me/message-settings` (M22 R10) for the dev mocks: absent = EVERYONE, a bad body is 400 COM-400. */
export function createMessageSettingsMock(options: { receive?: Receive } = {}) {
  let receive: Receive = options.receive ?? "EVERYONE";
  return {
    receive: () => receive,
    handlers: [
      http.get("/api/me/message-settings", () => HttpResponse.json({ receive })),
      http.put("/api/me/message-settings", async ({ request }) => {
        const body = await request.json() as { receive?: unknown };
        if (!receives.includes(body.receive as Receive)) return HttpResponse.json({ code: "COM-400" }, { status: 400 });
        receive = body.receive as Receive;
        return HttpResponse.json({ receive });
      }),
    ],
  };
}
