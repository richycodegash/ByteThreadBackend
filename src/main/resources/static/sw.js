// Minimal service worker. It exists so browsers treat the page as an installable app.
// It does not cache anything, so every request still goes to the network and updates show up immediately.
self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", event => event.waitUntil(self.clients.claim()));
self.addEventListener("fetch", () => {});
