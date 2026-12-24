import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync("app/src/main/assets/extensions/guard/guard.js", "utf8");

test("guard cancels subresources on ad hosts and respects the protection switch", () => {
  let onRequest, receive, urls;
  const port = {
    onMessage: { addListener(callback) { receive = callback; } },
    onDisconnect: { addListener() {} },
    postMessage() {},
  };
  const browser = {
    runtime: { connectNative: () => port },
    webRequest: {
      onBeforeRequest: {
        addListener(callback, options, flags) {
          assert.ok(flags.includes("blocking"));
          if (!options.types) {
            onRequest = callback;
            urls = options.urls;
          }
        },
      },
    },
  };
  runInNewContext(script, {browser, URL});
  assert.ok(urls.includes("*://*.doubleclick.net/*"));
  assert.ok(urls.includes("*://*.googlesyndication.com/*"));
  assert.ok(urls.every(url => /^\*:\/\/\*\.[a-z0-9.-]+\/\*$/.test(url)));
  assert.equal(onRequest({type: "main_frame"}).cancel, false);
  assert.equal(onRequest({type: "image"}).cancel, true);
  receive({enabled: false});
  assert.equal(onRequest({type: "script"}).cancel, false);
  assert.equal(onRequest({type: "script", incognito: true}).cancel, true);
  receive({enabled: true});
  assert.equal(onRequest({type: "xmlhttprequest"}).cancel, true);
  receive({enabled: true, sites: {"news.example": false}});
  const direct = {type: "script", frameId: 0, documentUrl: "https://news.example:8443/article"};
  assert.equal(onRequest(direct).cancel, false);
  assert.equal(onRequest({...direct, documentUrl: "https://ads.news.example/"}).cancel, true);
  assert.equal(onRequest({...direct, frameId: 7, frameAncestors: [{frameId: 0, url: "https://other.example/"}]}).cancel, true);
  assert.equal(onRequest({...direct, frameId: 4, documentUrl: "https://other.example/",
    frameAncestors: [{frameId: 0, url: "https://news.example/"}]}).cancel, false);
  receive({enabled: false, sites: {"news.example": true}});
  assert.equal(onRequest(direct).cancel, true);
  receive({enabled: false});
  assert.equal(onRequest(direct).cancel, false);
});

test("cold-start click removal never re-encodes other query fields or touches POSTs and account flows", () => {
  let navigate, receive;
  const port = {
    onMessage: { addListener(callback) { receive = callback; } },
    onDisconnect: { addListener() {} }, postMessage() {},
  };
  const browser = {
    runtime: {connectNative: () => port},
    webRequest: {onBeforeRequest: {addListener(callback, options) {
      if (options.types?.includes("main_frame")) navigate = callback;
    }}},
  };
  runInNewContext(script, {browser, URL});
  const go = {url: "https://news.example/read?k=a%20b&fbclid=123&q=1+2&msclkid=x#top",
    originUrl: "https://other.example/", method: "GET", type: "main_frame"};
  assert.equal(navigate(go).redirectUrl, undefined);
  receive({strip: true});
  assert.equal(navigate(go).redirectUrl, "https://news.example/read?k=a%20b&q=1+2#top");
  assert.equal(navigate({...go, url: "https://news.example/?fbclid=1#more"}).redirectUrl, "https://news.example/#more");
  for (const patch of [
    {method: "POST"}, {type: "sub_frame"}, {originUrl: null}, {originUrl: "https://news.example/"},
    {url: "https://accounts.example/login?fbclid=abc"}, {url: "https://shop.example/checkout?gclid=id"},
    {url: "https://object.example/?signature=xyz&fbclid=1"}, {url: "https://example.org/?state=xyz&fbclid=1"},
    {url: "https://news.example/?notfbclid=123"}, {url: "https://news.example/#?fbclid=123"},
  ]) assert.equal(navigate({...go, ...patch}).redirectUrl, undefined);
  receive({strip: false});
  assert.equal(navigate(go).redirectUrl, undefined);
});

test("ad requests respect the top-level tab's protection in each space", async () => {
  let receive, filter;
  const port = {
    onMessage: {addListener(callback) { receive = callback; }},
    onDisconnect: {addListener() {}}, postMessage() {},
  };
  const browser = {
    runtime: {connectNative: () => port},
    tabs: {async sendMessage(id, message, options) {
      assert.equal(message, "mellow-tab-protection");
      assert.equal(options.frameId, 0);
      if (id === 3) throw new Error("tab not connected");
      return id !== 2;
    }},
    webRequest: {onBeforeRequest: {addListener(callback, options) {
      if (!options.types) filter = callback;
    }}},
  };
  runInNewContext(script, {browser, URL, setTimeout});
  receive({enabled: true, spaces: true});
  for (const [tabId, expected] of [[1, true], [2, false], [3, true]]) {
    assert.equal((await filter({type: "image", tabId})).cancel, expected);
  }
  assert.equal(filter({type: "main_frame", tabId: 1}).cancel, false);
  assert.equal(filter({type: "image", tabId: 2, incognito: true}).cancel, true);
});
