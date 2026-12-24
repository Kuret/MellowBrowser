// Only the dedicated, top-level sign-in session has a native recipient.
if (window === window.top && location.origin === "https://accounts.firefox.com") {
  window.addEventListener("WebChannelMessageToChrome", async event => {
    try {
      const request = JSON.parse(event.detail);
      if (request.id !== "account_updates") return;
      const {command, messageId, data} = request.message;
      if (!["fxaccounts:fxa_status", "fxaccounts:can_link_account", "fxaccounts:oauth_login"].includes(command)) return;
      const args = {command};
      if (command === "fxaccounts:oauth_login") {
        args.code = data.code;
        args.state = data.state;
      }
      const allowed = await browser.runtime.sendNativeMessage("mellowLogin", args);
      if (allowed !== true || command === "fxaccounts:oauth_login") return;
      const status = command === "fxaccounts:fxa_status";
      const result = status
        ? {signedInUser: null, capabilities: {engines: [], can_link_account_uid: true}}
        : {ok: true};
      const response = {id: request.id, message: {command, messageId, data: result}};
      window.dispatchEvent(new CustomEvent("WebChannelMessageToContent", {detail: JSON.stringify(response)}));
      if (status) await browser.runtime.sendNativeMessage("mellowLogin", {command: "status_delivered"});
    } catch {
      // Ignore unrelated events and tabs outside a pending sign-in.
    }
  });
}
