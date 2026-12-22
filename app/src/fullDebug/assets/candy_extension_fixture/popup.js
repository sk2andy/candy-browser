"use strict";

document.getElementById("open-options").addEventListener("click", () => {
  browser.runtime.openOptionsPage();
});
browser.tabs.query({ active: true, currentWindow: true }).then(([tab]) => {
  if (!tab?.url?.endsWith("/extension-choice-fixture")) {
    window.setTimeout(() => browser.runtime.openOptionsPage(), 100);
    return;
  }
  document.getElementById("fixture-font").hidden = false;
});
