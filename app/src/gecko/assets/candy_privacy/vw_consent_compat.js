"use strict";

// The bundled cookie extension can hide this still-open native modal, leaving the page inert.
browser.contentScripts.register({
  matches: [
    "https://www.volkswagen.de/de/digital-giveaway.html",
    "https://www.volkswagen.de/de/digital-giveaway.html?*",
  ],
  css: [{ file: "vw_consent_compat.css" }],
  cssOrigin: "user",
  runAt: "document_start",
  allFrames: false,
}).catch(() => {});
