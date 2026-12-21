import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import vm from "node:vm";

const assets = new URL("../app/src/gecko/assets/candy_privacy/", import.meta.url);

test("Volkswagen compatibility registers only a top-frame stylesheet for the giveaway", () => {
  const calls = [];
  const register = async (options) => { calls.push(JSON.parse(JSON.stringify(options))); };
  vm.runInNewContext(readFileSync(new URL("vw_consent_compat.js", assets), "utf8"), {
    browser: { contentScripts: { register } },
  });
  assert.deepEqual(calls, [{
    matches: [
      "https://www.volkswagen.de/de/digital-giveaway.html",
      "https://www.volkswagen.de/de/digital-giveaway.html?*",
    ],
    css: [{ file: "vw_consent_compat.css" }],
    cssOrigin: "user",
    runAt: "document_start",
    allFrames: false,
  }]);
  const manifest = JSON.parse(readFileSync(new URL("manifest.json", assets), "utf8"));
  assert.ok(manifest.background.scripts.includes("vw_consent_compat.js"));
});

test("consent styling depends on the website's current open, modal, visible intent", () => {
  const css = readFileSync(new URL("vw_consent_compat.css", assets), "utf8");
  assert.match(css, /^html body dialog#ensModalWrapper\[open\]:modal\[role="dialog"\]\[aria-modal="true"\]:not\(\[hidden\], \[aria-hidden="true"\]\) \{/m);
  assert.equal(css.match(/\{/g)?.length, 1, "Do not style the underlying site or the dialog backdrop");
});
