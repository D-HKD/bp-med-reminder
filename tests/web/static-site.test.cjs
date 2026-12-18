"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const ROOT = path.resolve(__dirname, "..", "..");
const DOCS = path.join(ROOT, "docs");

function read(relativePath) {
  return fs.readFileSync(path.join(DOCS, relativePath), "utf8");
}

function assertAsset(relativePath) {
  const fullPath = path.join(DOCS, relativePath);
  assert.ok(fs.existsSync(fullPath), relativePath + " should exist");
  assert.ok(fs.statSync(fullPath).size > 0, relativePath + " should not be empty");
}

test("manifest.json is valid and its icons exist", () => {
  const manifest = JSON.parse(read("manifest.json"));
  assert.equal(manifest.display, "standalone");
  assert.equal(manifest.start_url, "./");
  assert.ok(manifest.icons.length >= 2);
  for (const icon of manifest.icons) {
    assertAsset(icon.src);
    assert.ok(fs.statSync(path.join(DOCS, icon.src)).size > 500, icon.src + " should be a real icon");
  }
});

test("index.html references the app shell and those files exist", () => {
  const html = read("index.html");
  const files = [
    "manifest.json",
    "styles.css",
    "reminder-core.js",
    "app.js",
    "icons/favicon.svg",
    "icons/apple-touch-icon.png"
  ];
  for (const file of files) {
    assert.ok(html.includes(file), "index.html should reference " + file);
  }
  for (const file of files.concat([
    "sw.js",
    "icons/icon-192.png",
    "icons/icon-512.png",
    "icons/icon-maskable-512.png"
  ])) {
    assertAsset(file);
  }
  assert.ok(fs.existsSync(path.join(DOCS, ".nojekyll")), ".nojekyll should exist");
});

test("service worker precaches every asset needed offline", () => {
  const sw = read("sw.js");
  const files = [
    "index.html",
    "styles.css",
    "app.js",
    "reminder-core.js",
    "manifest.json",
    "icons/icon-192.png",
    "icons/icon-512.png",
    "icons/icon-maskable-512.png",
    "icons/apple-touch-icon.png",
    "icons/favicon.svg"
  ];
  for (const file of files) {
    assert.ok(sw.includes('"' + file + '"'), "sw.js should precache " + file);
  }
});

test("reminder-core exposes the expected scheduling API", () => {
  const Core = require("../../docs/reminder-core.js");
  for (const name of [
    "nextOccurrence",
    "statusFor",
    "todayDoses",
    "pendingDoses",
    "historyPrune",
    "generateIcs",
    "encodeSharePayload",
    "decodeSharePayload"
  ]) {
    assert.equal(typeof Core[name], "function", name);
  }
});

test("the v1.1 convenience controls are present in the page", () => {
  const html = read("index.html");
  for (const id of [
    "quickTimes",
    "largeTextToggle",
    "shareSetupBtn",
    "toastMessage",
    "toastAction"
  ]) {
    assert.ok(html.includes('id="' + id + '"'), "index.html should contain #" + id);
  }
  assert.ok(html.includes("v1.1.0"), "the page should show the v1.1.0 version");
});
