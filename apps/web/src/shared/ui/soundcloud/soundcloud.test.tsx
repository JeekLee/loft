// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { SoundCloudCard, SoundCloudCredit } from "./index";
import { hideSoundCloudFrame } from "@/shared/lib/soundcloud";
import { getTabbables } from "@/shared/ui/overlay";
afterEach(cleanup);
it("renders Loft metadata, normal artwork and a marked canonical attribution link", () => {
  const props = { title: "Track", artist: "Artist", artwork: "https://i1.sndcdn.com/art.jpg", url: "https://soundcloud.com/artist/track" };
  render(<SoundCloudCard {...props} />);
  expect(screen.getByText("Track")).toBeTruthy(); expect(screen.getByText("Artist")).toBeTruthy();
  const credit = screen.getByRole("link", { name: "SoundCloud에서 듣기" });
  expect(credit.getAttribute("href")).toBe("https://soundcloud.com/artist/track");
  expect(credit.getAttribute("target")).toBe("_blank"); expect(credit.getAttribute("rel")).toBe("noopener noreferrer");
  expect(credit.querySelector("svg")).toBeTruthy();
  const art = document.querySelector("img")!; expect(art.style.imageRendering).toBe("auto");
  fireEvent.error(art); expect(document.querySelector("[data-soundcloud-art-fallback]")).toBeTruthy();
});
it("excludes the full-size hidden engine from the overlay focus trap", () => {
  const root = document.createElement("div"), frame = document.createElement("iframe"), button = document.createElement("button");
  hideSoundCloudFrame(frame); root.append(frame, button); document.body.append(root);
  expect(getTabbables(root)).toEqual([button]); expect(frame.style.width).toBe("320px");
  expect(frame.style.display).not.toBe("none"); expect(frame.style.visibility).toBe("visible");
  root.remove();
});

it("keeps the compact attribution accessible with canonical new-tab navigation", () => {
  const url = "https://soundcloud.com/artist/track";
  render(<SoundCloudCredit url={url} compact />);
  const credit = screen.getByRole("link", { name: "SoundCloud에서 듣기" });
  expect(credit.getAttribute("aria-label")).toBe("SoundCloud에서 듣기");
  expect(credit.getAttribute("title")).toBe("SoundCloud에서 듣기");
  expect(credit.getAttribute("href")).toBe("https://soundcloud.com/artist/track");
  expect(credit.getAttribute("target")).toBe("_blank");
  expect(credit.getAttribute("rel")).toBe("noopener noreferrer");
  expect(credit.querySelector("svg")?.getAttribute("aria-hidden")).toBe("true");
});
it("keeps the default text attribution unchanged", () => {
  const url = "https://soundcloud.com/artist/track";
  render(<SoundCloudCredit url={url} />);
  const credit = screen.getByRole("link", { name: "SoundCloud에서 듣기" });
  expect(credit.textContent).toBe("SoundCloud에서 듣기");
  expect(credit.hasAttribute("aria-label")).toBe(false);
  expect(credit.hasAttribute("title")).toBe(false);
});
