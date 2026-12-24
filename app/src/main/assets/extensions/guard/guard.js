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
let retry = 200;
function connect() {
  const config = browser.runtime.connectNative("mellowGuard");
  config.onMessage.addListener(value => {
    enabled = value.enabled === true;
    retry = 200;
    config.postMessage({enabled});
  });
  config.onDisconnect.addListener(() => {
    setTimeout(connect, retry);
    retry = Math.min(5000, retry * 2);
  });
}
connect();
browser.webRequest.onBeforeRequest.addListener(
  request => ({cancel: enabled && request.type !== "main_frame"}),
  {urls: hosts.map(host => "*://*." + host + "/*")},
  ["blocking"]
);
