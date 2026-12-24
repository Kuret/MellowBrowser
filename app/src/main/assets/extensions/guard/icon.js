// Keep site artwork local. Never query a third-party favicon service.
(async () => {
  if (browser.extension.inIncognitoContext) return;
  const links = Array.from(document.querySelectorAll('link[rel~="icon"], link[rel="apple-touch-icon"]'));
  const sources = [...links.map(link => link.href), new URL("/favicon.ico", location.origin).href];
  for (const source of [...new Set(sources)].slice(0, 5)) {
    try {
      const url = new URL(source);
      if (url.origin !== location.origin && url.protocol !== "data:") continue;
      const image = new Image();
      image.referrerPolicy = "no-referrer";
      image.crossOrigin = "anonymous";
      image.src = source;
      await image.decode();
      const canvas = document.createElement("canvas");
      canvas.width = canvas.height = 48;
      canvas.getContext("2d").drawImage(image, 0, 0, 48, 48);
      await browser.runtime.sendNativeMessage("mellowIcon", {png: canvas.toDataURL("image/png")});
      break;
    } catch {
      // A broken icon should not prevent trying the site's next candidate.
    }
  }
})();
