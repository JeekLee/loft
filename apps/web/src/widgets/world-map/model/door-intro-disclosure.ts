/** Native focus/touch access to the canvas intro, with a visibly rendered full-text detail. */
export function createDoorIntroDisclosure(parent: HTMLElement) {
  const button = document.createElement("button");
  button.type = "button";
  button.dataset.doorIntroRead = "";
  Object.assign(button.style, { position: "absolute", opacity: "0", height: "44px" });
  const detail = document.createElement("p");
  detail.id = "loft-door-intro-full";
  detail.setAttribute("role", "tooltip");
  detail.dataset.doorIntroFull = "";
  // This DOM detail uses the UI font; the original in-world pill remains Galmuri on canvas.
  detail.className = "pointer-events-auto absolute border border-border bg-surface-raised p-3 font-sans text-sm text-text";
  detail.style.overflowWrap = "anywhere";
  detail.hidden = true;
  detail.addEventListener("pointerdown", event => { event.preventDefault(); event.stopPropagation(); });
  detail.addEventListener("click", event => event.stopPropagation());
  button.setAttribute("aria-controls", detail.id);
  button.setAttribute("aria-expanded", "false");
  const hide = () => { detail.hidden = true; button.setAttribute("aria-expanded", "false"); };
  const show = () => {
    if (!detail.textContent) return;
    detail.hidden = false;
    button.setAttribute("aria-expanded", "true");
  };
  button.addEventListener("focus", show);
  let openOnPointerDown = false;
  button.addEventListener("pointerdown", () => { openOnPointerDown = !detail.hidden; });
  button.addEventListener("click", event => {
    event.stopPropagation();
    if (event.detail > 0 && openOnPointerDown) hide(); else show();
    openOnPointerDown = false;
  });
  button.addEventListener("blur", hide);
  button.addEventListener("keydown", event => {
    if (event.key !== "Escape") return;
    event.preventDefault(); event.stopPropagation(); hide();
  });
  parent.append(button, detail);
  return {
    button, detail, hide,
    update(text: string, label: string) {
      if (detail.textContent !== text) { hide(); detail.textContent = text; }
      button.hidden = !text;
      button.setAttribute("aria-label", label);
      button.setAttribute("aria-description", text);
    },
    destroy() { button.remove(); detail.remove(); },
  };
}
