import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync("app/src/main/assets/extensions/account/channel.js", "utf8");

function page({allow = true, top = true, origin = "https://accounts.firefox.com"} = {}) {
  const calls = [], responses = [];
  let receive;
  const window = {
    addEventListener(name, handler) {
      assert.equal(name, "WebChannelMessageToChrome");
      receive = handler;
    },
    dispatchEvent({type, detail}) {
      assert.equal(type, "WebChannelMessageToContent");
      responses.push(JSON.parse(detail));
    },
  };
  if (top) window.top = window;
  function CustomEvent(type, {detail}) { Object.assign(this, {type, detail}); }
  const browser = {runtime: {async sendNativeMessage(target, data) {
    calls.push({target, ...data});
    return allow;
  }}};
  runInNewContext(script, {window, browser, CustomEvent, location: {origin}});
  const send = async (command, data = {}, id = "account_updates") =>
    receive?.({detail: JSON.stringify({id, message: {command, messageId: "test-42", data}})});
  return {calls, responses, send};
}

test("the active Mozilla page receives a status reply and can continue after email entry", async () => {
  const {calls, responses, send} = page();
  await send("fxaccounts:fxa_status");
  await send("fxaccounts:can_link_account", {email: "test@example.com", uid: "example"});
  assert.deepEqual(calls, ["fxaccounts:fxa_status", "status_delivered", "fxaccounts:can_link_account"]
    .map(command => ({target: "mellowLogin", command})));
  assert.deepEqual(responses[0].message.data,
    {signedInUser: null, capabilities: {engines: [], can_link_account_uid: true}});
  assert.deepEqual(responses[1], {id: "account_updates", message: {
    command: "fxaccounts:can_link_account", messageId: "test-42", data: {ok: true},
  }});
});

test("only the top-level Mozilla page with a pending native flow receives a reply", async () => {
  for (const options of [{top: false}, {origin: "https://other.example"}, {allow: false}]) {
    const {responses, send} = page(options);
    await send("fxaccounts:fxa_status");
    await send("fxaccounts:can_link_account");
    assert.deepEqual(responses, []);
  }
  const {responses, send, calls} = page();
  await send("fxaccounts:login");
  await send("fxaccounts:can_link_account", {}, "other_channel");
  await send("fxaccounts:oauth_login", {code: "example", state: "test", sessionToken: "irrelevant"});
  assert.deepEqual(calls, [{target: "mellowLogin", command: "fxaccounts:oauth_login", code: "example", state: "test"}]);
  assert.deepEqual(responses, []);
});
