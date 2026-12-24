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
let perSpace = false;
let stripParameters = false;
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
    perSpace = value.spaces === true;
    stripParameters = value.strip === true;
    overrides = new Map(Object.entries(value.sites || {}).filter(([, flag]) => typeof flag === "boolean"));
    retry = 200;
    config.postMessage({enabled, strip: stripParameters});
  });
  config.onDisconnect.addListener(() => {
    setTimeout(connect, retry);
    retry = Math.min(5000, retry * 2);
  });
}
connect();
// Query only for ad hosts when spaces disagree. The receiving content script
// belongs to this extension and asks the Gecko session for its tab's setting.
function filterRequest(request) {
  if (request.type === "main_frame") return {cancel: false};
  if (!perSpace || request.incognito || request.tabId == null || request.tabId < 0) {
    return {cancel: protects(request)};
  }
  // Restrict access when the top-level document is still being attached.
  return browser.tabs.sendMessage(request.tabId, "mellow-tab-protection", {frameId: 0})
    .then(value => ({cancel: value !== false}), () => ({cancel: true}));
}

browser.webRequest.onBeforeRequest.addListener(
  filterRequest,
  {urls: hosts.map(host => "*://*." + host + "/*")},
  ["blocking"]
);

// Remote Settings loads asynchronously on cold startup. Cover common click IDs on
// cross-site GETs while preserving the original encoding of all other parameters.
const clickIds = ["fbclid", "msclkid", "gclid", "dclid"];
function removeClickIds(request) {
  if (!stripParameters || request.type !== "main_frame" || request.method !== "GET") return {};
  const source = request.originUrl || request.documentUrl;
  if (!source) return {};
  const url = request.url;
  try {
    const origin = new URL(source);
    const target = new URL(url);
    if (!["http:", "https:"].includes(origin.protocol) || origin.hostname === target.hostname ||
        target.username || target.password || !target.search) return {};
    if (/(?:^|[.\/_-])(?:accounts?|oauth2?|auth|authorize|login|sign-?in|checkout|pay(?:ment)?s?)(?:$|[.\/_-])/i
        .test(target.hostname + target.pathname)) return {};
  } catch { return {}; }
  const start = url.indexOf("?");
  const fragment = url.indexOf("#");
  const end = fragment < 0 ? url.length : fragment;
  if (start < 0 || start >= end) return {};
  const parts = url.slice(start + 1, end).split("&");
  if (parts.some(part => /^(?:sig(?:nature)?|x-amz-.+|x-goog-.+|token|key|state|code|access_token|redirect_uri)=/i.test(part))) return {};
  const kept = parts.filter(part => !clickIds.includes(part.split("=", 1)[0].toLowerCase()));
  if (kept.length === parts.length) return {};
  return {redirectUrl: url.slice(0, start) + (kept.length ? "?" + kept.join("&") : "") + url.slice(end)};
}

browser.webRequest.onBeforeRequest.addListener(
  removeClickIds,
  {urls: clickIds.map(key => "*://*/*" + key + "=*"), types: ["main_frame"]},
  ["blocking"]
);
