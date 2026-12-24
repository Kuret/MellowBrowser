// Small baseline for ad-serving hosts. Gecko maintains the classifier lists.
// Never cancel a top-level visit or an address typed by the user.
const hosts = [
  "2mdn.net", "adform.net", "adnxs.com", "adsrvr.org", "adsymptotic.com",
  "advertising.com", "amazon-adsystem.com", "bidswitch.net", "casalemedia.com",
  "criteo.com", "criteo.net", "doubleclick.net", "googleadservices.com",
  "googlesyndication.com", "googletagservices.com", "indexww.com",
  "media.net", "openx.net", "outbrain.com", "pubmatic.com", "quantserve.com",
  "rubiconproject.com", "sharethrough.com", "smartadserver.com", "taboola.com",
  "teads.tv", "yieldmo.com", "yieldlab.net"
];

let enabled = true;
const config = browser.runtime.connectNative("mellowGuard");
config.onMessage.addListener(value => { enabled = value.enabled === true; });
browser.webRequest.onBeforeRequest.addListener(
  request => ({cancel: enabled && request.type !== "main_frame"}),
  {urls: hosts.map(host => "*://*." + host + "/*")},
  ["blocking"]
);
