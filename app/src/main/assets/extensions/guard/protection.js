// This handler is only visible to our own extension. Page scripts have no native messaging access.
browser.runtime.onMessage.addListener((message, sender) => {
  if (message !== "mellow-tab-protection" || sender.id !== browser.runtime.id) return;
  return browser.runtime.sendNativeMessage("mellowProtection", {});
});
