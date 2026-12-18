/* 血壓藥提提你（網頁版）Service Worker
 * 快取靜態資產作離線使用；亦負責顯示通知同處理通知 click。
 * 注意：呢個 app 冇 server / push，所以通知只會喺頁面開住嗰陣由 app.js 發出。
 */
"use strict";

const VERSION = "1.1.0";
const CACHE = "bpmed-web-" + VERSION;
const SCOPE = self.registration.scope;

function asset(path) {
  return new URL(path, SCOPE).href;
}

const PRECACHE = [
  "",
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
].map(asset);

self.addEventListener("install", function (event) {
  event.waitUntil(
    caches
      .open(CACHE)
      .then(function (cache) {
        return cache.addAll(PRECACHE);
      })
      .then(function () {
        return self.skipWaiting();
      })
  );
});

self.addEventListener("activate", function (event) {
  event.waitUntil(
    caches
      .keys()
      .then(function (keys) {
        return Promise.all(
          keys
            .filter(function (key) {
              return key.indexOf("bpmed-web-") === 0 && key !== CACHE;
            })
            .map(function (key) {
              return caches.delete(key);
            })
        );
      })
      .then(function () {
        return self.clients.claim();
      })
  );
});

self.addEventListener("fetch", function (event) {
  const request = event.request;
  if (request.method !== "GET") return;

  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;

  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request)
        .then(function (response) {
          if (response && response.ok) {
            const copy = response.clone();
            caches.open(CACHE).then(function (cache) {
              cache.put(asset("index.html"), copy);
            });
          }
          return response;
        })
        .catch(function () {
          return caches.match(asset("index.html")).then(function (cached) {
            return cached || caches.match(asset("")) || Response.error();
          });
        })
    );
    return;
  }

  event.respondWith(
    caches.match(request).then(function (cached) {
      if (cached) return cached;
      return fetch(request)
        .then(function (response) {
          if (response && response.ok) {
            const copy = response.clone();
            caches.open(CACHE).then(function (cache) {
              cache.put(request, copy);
            });
          }
          return response;
        })
        .catch(function () {
          return Response.error();
        });
    })
  );
});

self.addEventListener("notificationclick", function (event) {
  const notification = event.notification;
  const data = notification.data || {};
  const action = event.action || "open";
  notification.close();

  event.waitUntil(
    (async function () {
      const windowClients = await self.clients.matchAll({
        type: "window",
        includeUncontrolled: true
      });

      const scopeUrl = new URL(SCOPE);
      let target = null;
      for (const client of windowClients) {
        try {
          const clientUrl = new URL(client.url);
          if (
            clientUrl.origin === scopeUrl.origin &&
            clientUrl.pathname.indexOf(scopeUrl.pathname) === 0
          ) {
            target = client;
            break;
          }
        } catch (_error) {
          // Ignore malformed client URLs and try the next one.
        }
      }

      if (target) {
        await target.focus();
        target.postMessage({
          type: "reminder-action",
          action: action,
          data: data
        });
        return;
      }

      const url = new URL(SCOPE);
      url.searchParams.set("action", action);
      if (data.medId) url.searchParams.set("medId", data.medId);
      if (data.time) url.searchParams.set("time", data.time);
      if (data.scheduledAt) url.searchParams.set("scheduledAt", String(data.scheduledAt));
      if (data.doseKey) url.searchParams.set("doseKey", data.doseKey);
      url.hash = "today";
      await self.clients.openWindow(url.href);
    })()
  );
});
