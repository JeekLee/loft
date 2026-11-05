const candidates =
  'a[href],area[href],button,input,select,textarea,summary,iframe,[contenteditable="true"],[tabindex]';

/** DOM order for tabindex=0; positive tabindex precedes it in ascending order. */
export function getTabbables(root: HTMLElement): HTMLElement[] {
  const eligible = [...root.querySelectorAll<HTMLElement>(candidates)].filter(
    (element) => {
      if (
        element.tabIndex < 0 ||
        element.matches(':disabled,input[type="hidden"]') ||
        element.closest("[hidden],[inert]")
      )
        return false;
      for (
        let ancestor: HTMLElement | null = element;
        ancestor;
        ancestor = ancestor.parentElement
      ) {
        const style = getComputedStyle(ancestor);
        if (
          style.display === "none" ||
          style.visibility === "hidden" ||
          style.visibility === "collapse"
        )
          return false;
      }
      return true;
    },
  );
  return eligible
    .filter((element) => {
      if (
        !(element instanceof HTMLInputElement) ||
        element.type !== "radio" ||
        !element.name
      )
        return true;
      const group = eligible.filter(
        (other): other is HTMLInputElement =>
          other instanceof HTMLInputElement &&
          other.type === "radio" &&
          other.name === element.name &&
          other.form === element.form,
      );
      return element === (group.find((radio) => radio.checked) ?? group[0]);
    })
    .sort((a, b) => (a.tabIndex || Infinity) - (b.tabIndex || Infinity));
}
