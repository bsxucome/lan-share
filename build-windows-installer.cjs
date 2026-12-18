const fs = require("node:fs");
const path = require("node:path");
const { spawnSync } = require("node:child_process");
const { version } = require("./package.json");
const signing = require("./windows/signing.cjs");

const compiler = process.env.INNO_SETUP_ISCC || "ISCC.exe";
const output = path.resolve(process.argv[2] || path.join(__dirname, "build"));
const stage = fs.mkdtempSync(path.join(__dirname, "sea-installer-"));
const app = path.join(stage, "LanShare.exe");
const installer = path.join(output, `LanShare-Windows-x64-Setup-v${version}.exe`);

function run(executable, args) {
  const result = spawnSync(executable, args, {stdio: "inherit", windowsHide: true});
  if (result.status !== 0) throw result.error || new Error(`${path.basename(executable)} exited with ${result.status}`);
}

try {
  fs.mkdirSync(output, {recursive: true});
  run(process.execPath, [path.join(__dirname, "build-windows.cjs"), app]);
  run(compiler, ["/Qp", `/DAppVersion=${version}`, `/DAppSource=${app}`, `/DSigningCache=${stage}`, `/O${output}`,
    ...signing.innoArgs(), path.join(__dirname, "windows", "LanShare.iss")]);
  signing.verify(installer);
  console.log(`${installer} (${Math.round(fs.statSync(installer).size / 1024 / 1024 * 10) / 10} MiB)`);
} finally {
  fs.rmSync(stage, {recursive: true, force: true});
}
