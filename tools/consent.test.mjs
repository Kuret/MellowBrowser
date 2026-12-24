import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync("app/src/main/assets/extensions/guard/consent.js", "utf8");

async function simulate(options = {}) {
  let clicks = 0, checks = 0, observing = false;
  const timers = new Map(), events = new Map();
  class MutationObserver {
    observe() { observing = true; }
    disconnect() { observing = false; }
  }
  class HTMLButtonElement {
    innerText = options.label || "Reject all";
    textContent = options.hiddenText || this.innerText;
    disabled = options.disabled;
    form = options.form;
    closest() { return options.link; }
    matches() { return options.submit; }
    hasAttribute(name) { return name === "aria-label" && !!options.aria; }
    getAttribute() { return options.aria; }
    checkVisibility() { return !options.hidden; }
    getBoundingClientRect() { return {left: 10, top: 10, width: 120, height: 45}; }
    contains(node) { return node === this; }
    click() { clicks++; }
  }
  const button = new HTMLButtonElement();
  const panel = { contains: () => !options.outside, querySelector: () => !options.noAccept };
  const location = {href: options.url || "https://example.org/article"};
  const document = {
    hidden: false,
    contentType: "text/html",
    querySelector: () => options.sensitive,
    getElementById: name => {
      if (name === "onetrust-banner-sdk") return panel;
      if (name === "onetrust-reject-all-handler") return button;
      return null;
    },
    querySelectorAll: () => options.duplicate ? [button, button] : [button],
    elementFromPoint: () => options.covered ? {} : button,
  };
  const browser = {
    extension: { inIncognitoContext: options.private },
    runtime: {
      async sendNativeMessage(channel, data) {
        assert.equal(channel, "mellowConsent");
        assert.deepEqual(Object.keys(data), ["check"]);
        if (++checks === 2) {
          if (options.escape) events.get("pointerdown")();
          if (options.changed) button.innerText = "Allow";
          if (options.moved) location.href += "#changed";
          if (options.revoked) return false;
        }
        return !options.off;
      }
    },
  };
  const self = {};
  await runInNewContext(script, {
    browser, document, location, self, top: options.frame ? {} : self, MutationObserver, HTMLButtonElement,
    setTimeout(callback, ms) { timers.set(ms, callback); return ms; },
    clearTimeout(id) { timers.delete(id); },
    addEventListener(name, callback) { events.set(name, callback); },
    removeEventListener(name) { events.delete(name); },
  });
  const began = observing;
  for (const ms of [...timers.keys()].sort((a, b) => a - b)) await timers.get(ms)?.();
  assert.equal(observing, false);
  assert.equal(events.size, 0);
  return {clicks, checks, began};
}

test("only click a visible, explicit rejection after a second policy check", async () => {
  for (const label of ["Reject all", " Alles  weigeren ", "Alle ablehnen", "Tout refuser"]) {
    assert.deepEqual(await simulate({label}), {clicks: 1, checks: 2, began: true});
  }
});

test("no page observer while off, in private browsing or in a subframe", async () => {
  assert.deepEqual(await simulate({off: true}), {clicks: 0, checks: 1, began: false});
  for (const options of [{private: true}, {frame: true}]) {
    assert.deepEqual(await simulate(options), {clicks: 0, checks: 0, began: false});
  }
});

test("leave ambiguous, sensitive and changing choices untouched", async () => {
  const fixtures = [
    {label: "I agree"}, {label: "Reject all but essential"}, {aria: "Accept all"}, {hiddenText: "Allow"},
    {url: "https://accounts.example.org/authorize"}, {url: "https://example.org/checkout/confirm"},
    {url: "https://example.org/#/sign-in"}, {url: "https://example.org/afrekenen"},
    ...["sensitive", "disabled", "form", "link", "submit", "hidden", "outside", "noAccept", "duplicate",
      "covered", "escape", "changed", "moved", "revoked"].map(name => ({[name]: true})),
  ];
  for (const options of fixtures) assert.equal((await simulate(options)).clicks, 0, JSON.stringify(options));
});
