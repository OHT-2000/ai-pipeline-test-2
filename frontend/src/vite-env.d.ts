/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_AUTH_STUB?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}

interface Window {
  __themeAtDomContentLoaded?: string | null;
}
