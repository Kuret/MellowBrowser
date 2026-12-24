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
          onRequest = callback;
          urls = options.urls;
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
