// Notifications only. Nothing is cached, so the app is always current.
self.addEventListener("push", (event) => {
  const m = event.data.json();
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((open) => {
      if (open.some((c) => c.focused && new URL(c.url).pathname === m.url)) return; // already looking at it
      return self.registration.showNotification(m.title, { body: m.body, tag: m.tag, icon: "/icon-192.png", data: m.url });
    }),
  );
});
self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then(async (open) => {
      const url = new URL(event.notification.data, self.location.origin).href;
      const tab = open.find((c) => c.url === url);
      return tab ? tab.focus() : self.clients.openWindow(url);
    }),
  );
});
