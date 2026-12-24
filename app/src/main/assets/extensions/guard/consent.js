// Top-level, foreground documents only. Never hide a notice or choose an acceptance path.
(async () => {
  if (self !== top || browser.extension.inIncognitoContext || document.contentType !== "text/html") return;
  const permitted = async () => {
    try {
      return (await browser.runtime.sendNativeMessage("mellowConsent", {check: true})) === true;
    } catch { return false; }
  };
  if (!(await permitted()) || document.hidden) return;
  const initial = location.href;
  const controls = [
    ["onetrust-banner-sdk", "onetrust-reject-all-handler", "onetrust-accept-btn-handler"],
    ["CybotCookiebotDialog", "CybotCookiebotDialogBodyButtonDecline", "CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll"]
  ];
  const labels = new Set([
    "reject all", "reject all cookies", "reject optional cookies", "decline all",
    "alle weigeren", "alles weigeren", "alle cookies weigeren", "alle afwijzen",
    "alle ablehnen", "alle cookies ablehnen", "tout refuser", "refuser tout",
    "rechazar todo", "rechazar todas", "rifiuta tutto"
  ]);
  const explicit = text => !!text && labels.has(text.trim().toLowerCase().replace(/\s+/g, " "));
  function sensitive() {
    if (location.href !== initial || document.hidden) return true;
    if (/(?:^|[.\/?#&=_-])(?:accounts?|auth|authorize|oauth2?|sign-?in|sign-?up|log-?in|register|verify|pay(?:ment)?s?|billing|checkout|cart|orders?|secure|inloggen|betalen|afrekenen)(?:$|[.\/?#&=_:-])/i.test(initial)) return true;
    return !!document.querySelector('input[type="password"],input[type="email"],input[autocomplete*="username" i],' +
      'input[autocomplete*="cc-" i],input[autocomplete*="one-time-code" i],form[action*="login" i],' +
      'form[action*="checkout" i],iframe[src*="stripe.com" i],iframe[src*="paypal.com" i]');
  }
  function candidate() {
    if (sensitive()) return null;
    const matches = controls.filter(([root]) => document.getElementById(root));
    if (matches.length !== 1) return null;
    const [panel, reject, accept] = matches[0];
    const root = document.getElementById(panel);
    const button = document.getElementById(reject);
    if (!(button instanceof HTMLButtonElement) || !root.contains(button) ||
        !root.querySelector("#" + accept) || document.querySelectorAll("#" + reject).length !== 1) return null;
    if (button.disabled || button.form || button.closest('a,form,[hidden],[inert],[contenteditable],[aria-hidden="true"]') ||
        button.matches('[form],[formaction],[aria-disabled="true"],[type]:not([type="button" i])')) return null;
    if (!explicit(button.innerText) || !explicit(button.textContent)) return null;
    for (const attr of ["aria-label", "title"]) {
      if (button.hasAttribute(attr) && !explicit(button.getAttribute(attr))) return null;
    }
    if (!button.checkVisibility({opacityProperty: true, visibilityProperty: true})) return null;
    const box = button.getBoundingClientRect();
    if (box.width < 18 || box.height < 12) return null;
    const front = document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2);
    return front && button.contains(front) ? button : null;
  }

  let stopped = false, pending = false, timer, deadline;
  const observer = new MutationObserver(schedule);
  const cancel = ["pagehide", "pointerdown", "keydown", "visibilitychange"];
  function stop() {
    stopped = true;
    observer.disconnect();
    clearTimeout(deadline);
    clearTimeout(timer);
    for (const event of cancel) removeEventListener(event, stop, true);
  }
  async function check() {
    timer = undefined;
    if (stopped || pending) return;
    if (sensitive()) { stop(); return; }
    const button = candidate();
    if (!button) return;
    pending = true;
    const confirmed = await permitted();
    if (stopped) return;
    stop();
    if (confirmed && candidate() === button) button.click();
  }
  function schedule() {
    if (!timer && !stopped && !pending) timer = setTimeout(check, 180);
  }
  for (const event of cancel) addEventListener(event, stop, true);
  observer.observe(document, {childList: true, subtree: true, attributes: true, attributeFilter: ["hidden", "class", "style"]});
  deadline = setTimeout(stop, 8000);
  schedule();
})();
