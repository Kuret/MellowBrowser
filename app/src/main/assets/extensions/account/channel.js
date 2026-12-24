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
      const result = await browser.runtime.sendNativeMessage("mellowLogin", args);
      if (result) {
        const response = {id: request.id, message: {command, messageId, data: result}};
        window.dispatchEvent(new CustomEvent("WebChannelMessageToContent", {detail: JSON.stringify(response)}));
      }
    } catch {
      // Ignore unrelated events and tabs outside a pending sign-in.
    }
  });
}
