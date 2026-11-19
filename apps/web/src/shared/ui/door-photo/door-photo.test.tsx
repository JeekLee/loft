// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { isLegacyDoorPhoto } from "@/shared/lib/door-photo";
import { DoorPhoto } from ".";
const studioId = "room";
const alt = "photo";
afterEach(cleanup);
it.each([20, 96])("chooses image rendering from loaded %ipx dimensions", (size) => {
  render(<DoorPhoto studioId={studioId} version={1} alt={alt} />);
  const image = screen.getByAltText("photo");
  Object.defineProperties(image, { naturalWidth: { value: size }, naturalHeight: { value: size } });
  fireEvent.load(image);
  expect(image.style.imageRendering).toBe(size === 20 ? "pixelated" : "auto");
  expect(isLegacyDoorPhoto({ naturalWidth: size, naturalHeight: size })).toBe(size === 20);
});
it("resets legacy rendering when the photo version changes", () => {
  const view = render(<DoorPhoto studioId={studioId} version={1} alt={alt} />);
  const image = screen.getByAltText("photo");
  Object.defineProperties(image, { naturalWidth: { value: 20 }, naturalHeight: { value: 20 } });
  fireEvent.load(image);
  view.rerender(<DoorPhoto studioId={studioId} version={2} alt={alt} />);
  expect(image.style.imageRendering).toBe("auto");
});
