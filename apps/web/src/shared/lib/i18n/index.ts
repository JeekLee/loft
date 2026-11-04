import i18next, { type i18n as I18n } from "i18next";
import { initReactI18next, useTranslation } from "react-i18next";

import ko from "./ko.json";

export const defaultLanguage = "ko";
export const resources = { ko: { translation: ko } } as const;

declare module "i18next" {
  interface CustomTypeOptions {
    resources: (typeof resources)["ko"];
  }
}

/** App-wide i18next instance. Resources are bundled, so init is synchronous. */
export const i18n: I18n = i18next.createInstance();

void i18n.use(initReactI18next).init({
  lng: defaultLanguage,
  fallbackLng: defaultLanguage,
  resources,
  interpolation: { escapeValue: false },
  initAsync: false,
});

/** Translate outside React. Inside components prefer `useTranslation()`. */
export const t = i18n.t.bind(i18n);

export { useTranslation };
