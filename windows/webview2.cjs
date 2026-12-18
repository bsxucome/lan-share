const fs = require("node:fs");
const path = require("node:path");
const { createHash } = require("node:crypto");

const version = "1.0.2903.40";
const digest = "ef128016dd1e51c59178c827ed5b8aa3322c57afa8675d930f8109505542ad74";
const sources = {
  "Microsoft.Web.WebView2.Core.dll": "lib/net462/Microsoft.Web.WebView2.Core.dll",
  "Microsoft.Web.WebView2.WinForms.dll": "lib/net462/Microsoft.Web.WebView2.WinForms.dll",
  "WebView2Loader.dll": "runtimes/win-x64/native/WebView2Loader.dll",
  "WebView2-LICENSE.txt": "LICENSE.txt",
};

function prepare(stage, run) {
  const cache = path.join(__dirname, "..", "build", "webview2");
  fs.mkdirSync(cache, {recursive: true});
  const packageFile = process.env.LAN_SHARE_WEBVIEW2_NUPKG || path.join(cache, `webview2-${version}.nupkg`);
  const valid = filename => fs.existsSync(filename) &&
    createHash("sha256").update(fs.readFileSync(filename)).digest("hex") === digest;
  if (!valid(packageFile)) {
    if (process.env.LAN_SHARE_WEBVIEW2_NUPKG) throw new Error("Unexpected WebView2 SDK SHA-256");
    const url = `https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/${version}/microsoft.web.webview2.${version}.nupkg`;
    run(["--fail", "--location", "--silent", "--show-error", "--output", packageFile, url], "curl.exe");
    if (!valid(packageFile)) throw new Error("Unexpected WebView2 SDK SHA-256");
  }
  const sdk = path.join(stage, "webview2");
  fs.mkdirSync(sdk);
  run(["-xf", packageFile, "-C", sdk, ...Object.values(sources)], "tar.exe");
  return Object.fromEntries(Object.entries(sources).map(([name, file]) => [name, path.join(sdk, file)]));
}

module.exports = {prepare};
