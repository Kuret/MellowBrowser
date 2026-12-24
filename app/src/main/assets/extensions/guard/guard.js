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
let overrides = new Map();

function protects(request) {
  if (request.incognito) return true;
  // A nested frame must not be able to opt its embedding site out of filtering.
  const top = request.frameAncestors?.find(frame => frame.frameId === 0)?.url;
  const source = top || (request.frameId > 0 && request.parentFrameId !== 0
    ? null : request.documentUrl || request.originUrl);
  if (!source || !overrides.size) return enabled;
  try {
    const domain = new URL(source).hostname.toLowerCase().replace(/\.+$/, "");
    return overrides.get(domain) ?? enabled;
  } catch {
    return enabled;
  }
}
let retry = 200;
function connect() {
  const config = browser.runtime.connectNative("mellowGuard");
  config.onMessage.addListener(value => {
    enabled = value.enabled === true;
    overrides = new Map(Object.entries(value.sites || {}).filter(([, flag]) => typeof flag === "boolean"));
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
  request => ({cancel: request.type !== "main_frame" && protects(request)}),
  {urls: hosts.map(host => "*://*." + host + "/*")},
  ["blocking"]
);
