import assert from "node:assert/strict";
import fs from "node:fs";
import test from "node:test";
import vm from "node:vm";

const asset = (name) => fs.readFileSync(
  new URL(`../app/src/gecko/assets/candy_privacy/${name}`, import.meta.url),
  "utf8",
);

test("only the HTTPS Entra sign-in origin gets the document-start WebAuthn fallback", () => {
  const manifest = JSON.parse(asset("manifest.json"));
  const registrations = manifest.content_scripts.filter(
    (entry) => entry.js.includes("webauthn_unavailable.js"),
  );
  assert.equal(registrations.length, 1);
  assert.deepEqual(registrations[0], {
    matches: ["https://login.microsoftonline.com/*"],
    js: ["webauthn_unavailable.js"],
    run_at: "document_start",
    all_frames: true,
    match_origin_as_fallback: true,
  });
});

test("Entra fallback hides only the WebAuthn constructor", () => {
  const credentials = {};
  const page = { PublicKeyCredential: function PublicKeyCredential() {}, navigator: { credentials } };
  vm.runInNewContext(asset("webauthn_unavailable.js"), { window: { wrappedJSObject: page } });
  assert.equal("PublicKeyCredential" in page, false);
  assert.equal(page.navigator.credentials, credentials);
});
