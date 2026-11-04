import { describe, expect, it } from "vitest";

import { channelOf, HALL_CHANNEL, studioChannel } from "./channel";

const place = (over: Partial<Parameters<typeof channelOf>[0]> = {}) => ({
  status: "joined",
  floor: { number: 1 },
  studio: null,
  ...over,
});

describe("channelOf (plan P7: room = studio:<id>, floor 1 = hall, elsewhere none)", () => {
  it("floor 1 outside the rooms is the hall", () => {
    expect(channelOf(place())).toBe(HALL_CHANNEL);
    expect(HALL_CHANNEL).toBe("hall");
  });

  it("inside a studio room is that studio's channel (whatever floor its door is on)", () => {
    expect(channelOf(place({ studio: { studioId: "public-1" } }))).toBe("studio:public-1");
    expect(channelOf(place({ floor: { number: 3 }, studio: { studioId: "abc" } }))).toBe(studioChannel("abc"));
  });

  it("2nd floor and up hallways are quiet", () => {
    expect(channelOf(place({ floor: { number: 2 } }))).toBeNull();
  });

  it("no channel before the first join or after a refused one; the place stays while reconnecting", () => {
    expect(channelOf(place({ status: "idle", floor: null }))).toBeNull();
    expect(channelOf(place({ status: "rejected" }))).toBeNull();
    expect(channelOf(place({ status: "offline" }))).toBe(HALL_CHANNEL);
    expect(channelOf(place({ status: "joining", floor: null }))).toBeNull();
  });
});
