import { createRoot } from "react-dom/client";
import { useState } from "react";
import { Modal } from "../../../src/shared/ui/modal";
import { GameWindow } from "../../../src/shared/ui/window";
import "../../../src/app/styles.css";
import "../../../src/shared/lib/i18n";
function HiddenControls() {
  return (
    <>
      <input type="hidden" />
      <button style={{ display: "none" }}>hidden display</button>
      <span style={{ display: "none" }}>
        <button>hidden ancestor display</button>
      </span>
      <span style={{ visibility: "hidden" }}>
        <button>hidden ancestor visibility</button>
      </span>
      <button disabled tabIndex={0}>
        disabled
      </button>
      <button tabIndex={-1}>negative</button>
    </>
  );
}
function Fixture() {
  const reverse = new URLSearchParams(location.search).has("reverse");
  const Parent = reverse ? Modal : GameWindow;
  const Child = reverse ? GameWindow : Modal;
  const [parent, setParent] = useState(false);
  const [child, setChild] = useState(false);
  return (
    <>
      <button onClick={() => setParent(true)}>open parent</button>
      {parent && (
        <Parent title="Parent" onClose={() => setParent(false)}>
          <button onClick={() => setChild(true)}>open child</button>
          <HiddenControls />
          {child && (
            <Child title="Child" onClose={() => setChild(false)}>
              <button>child action</button>
              <HiddenControls />
            </Child>
          )}
        </Parent>
      )}
    </>
  );
}
createRoot(document.getElementById("root")).render(<Fixture />);
