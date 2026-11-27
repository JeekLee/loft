import { configure } from "@testing-library/dom";

// Wait for the asserted DOM condition even when another build delays React/MSW.
// This is a ceiling, not a sleep: successful conditions still resolve immediately.
configure({ asyncUtilTimeout: 10_000 });
