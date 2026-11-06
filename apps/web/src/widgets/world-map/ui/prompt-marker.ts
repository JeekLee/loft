/** The prompt marker shares its screen position with Phaser's prompt padding. */
export function createPromptMarker(parent: HTMLElement, label: string) {
  const marker = document.createElement("span");
  marker.className = "quest-prompt-marker";
  marker.textContent = "!";
  marker.setAttribute("role", "img");
  marker.setAttribute("aria-label", label);
  marker.hidden = true;
  parent.append(marker);
  return marker;
}
