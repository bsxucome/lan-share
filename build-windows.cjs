const fs = require("node:fs");
const path = require("node:path");
const { spawnSync } = require("node:child_process");
const { NtExecutable, NtExecutableResource, Resource } = require("resedit");
const { version } = require("./package.json");
const { sign } = require("./windows/signing.cjs");
const webview2 = require("./windows/webview2.cjs");

if (process.platform !== "win32" || process.arch !== "x64") {
  throw new Error("Build on Windows x64 with Node.js 24.");
}

const result = path.resolve(process.argv[2] || path.join(__dirname, "build", "LanShare-Windows-x64.exe"));
const stage = fs.mkdtempSync(path.join(__dirname, "sea-"));
const payload = path.join(stage, "lan-share.blob");
const picker = path.join(stage, "LanSharePicker.exe");
const desktop = path.join(stage, "LanShareDesktop.exe");
const manifest = path.join(stage, "sea.json");
const icon = path.join(__dirname, "windows", "LanShare.ico");
const engine = require.resolve("postject/dist/cli.js");
const assetFiles = ["index.html","join.html","join.js","app.css","app.js","qr.js","icon.svg"];
const assets = Object.fromEntries(assetFiles.map(file => [file,path.join(__dirname,"web",file)]));
assets["Node.js-LICENSE.txt"] = path.join(__dirname,"licenses","Node.js-LICENSE.txt");
assets["LanSharePicker.exe"] = picker;
assets["package.json"] = path.join(__dirname, "package.json");
assets["discovery.cjs"] = path.join(__dirname, "discovery.cjs");

function run(args, executable = process.execPath) {
  const operation = spawnSync(executable,args,{stdio:"inherit",windowsHide:true});
  if (operation.status !== 0) throw operation.error || new Error(`Build command exited with ${operation.status}`);
}

try {
  const compiler = path.join(process.env.WINDIR || "C:/Windows","Microsoft.NET/Framework64/v4.0.30319/csc.exe");
  run(["/nologo","/target:winexe","/codepage:65001","/optimize+","/out:" + picker,
    "/win32manifest:" + path.join(__dirname,"windows","ChooseFiles.manifest"),
    "/r:System.Drawing.dll","/r:System.Windows.Forms.dll","/r:System.Web.Extensions.dll",
    path.join(__dirname,"windows","ChooseFiles.cs")],compiler);
  sign(picker);
  const sdk = webview2.prepare(stage, run);
  run(["/nologo", "/target:winexe", "/platform:x64", "/codepage:65001", "/optimize+", "/out:" + desktop,
    "/win32icon:" + icon,
    "/win32manifest:" + path.join(__dirname, "windows", "ChooseFiles.manifest"),
    "/r:System.Drawing.dll", "/r:System.Windows.Forms.dll",
    "/r:" + sdk["Microsoft.Web.WebView2.Core.dll"], "/r:" + sdk["Microsoft.Web.WebView2.WinForms.dll"],
    path.join(__dirname, "windows", "DesktopWindow.cs")], compiler);
  sign(desktop);
  Object.assign(assets, sdk, {"LanShareDesktop.exe": desktop});
  fs.writeFileSync(manifest,JSON.stringify({
    main:path.join(__dirname,"server.cjs"),output:payload,disableExperimentalSEAWarning:true,assets,
  }));
  run(["--experimental-sea-config",manifest]);
  fs.mkdirSync(path.dirname(result),{recursive:true});
  const executable = NtExecutable.from(fs.readFileSync(process.execPath), { ignoreCert: true });
  const resources = NtExecutableResource.from(executable);
  for (const info of Resource.VersionInfo.fromEntries(resources.entries)) {
    info.setFileVersion(version);
    info.setProductVersion(version);
    for (const language of info.getAllLanguagesForStringValues()) {
      info.setStringValues(language, {
        FileDescription: "局域网分享", ProductName: "局域网分享",
        FileVersion: version, ProductVersion: version,
        InternalName: "LanShare", OriginalFilename: "LanShare-Windows-x64.exe",
      });
    }
    info.outputToResourceEntries(resources.entries);
  }
  resources.outputResource(executable);
  const image = Buffer.from(executable.generate());
  const peOffset = image.readUInt32LE(0x3c);
  // IMAGE_OPTIONAL_HEADER.Subsystem: IMAGE_SUBSYSTEM_WINDOWS_GUI.
  image.writeUInt16LE(2, peOffset + 24 + 68);
  fs.writeFileSync(result, image);
  run([engine,result,"NODE_SEA_BLOB",payload,"--sentinel-fuse","NODE_SEA_FUSE_fce680ab2cc467b6e072b8b5df1996b2"]);
  sign(result);
  console.log(result);
} finally {
  fs.rmSync(stage,{recursive:true,force:true});
}
