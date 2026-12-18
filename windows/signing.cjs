const { spawnSync } = require("node:child_process");

const certificate = process.env.LAN_SHARE_SIGN_CERTIFICATE;
const executable = process.env.LAN_SHARE_SIGNTOOL;
const timestamp = "http://timestamp.digicert.com";

if (Boolean(certificate) !== Boolean(executable)) {
  throw new Error("Configure both LAN_SHARE_SIGN_CERTIFICATE and LAN_SHARE_SIGNTOOL to sign Windows builds.");
}
if (certificate && !/^[0-9a-f]{40}$/i.test(certificate)) {
  throw new Error("LAN_SHARE_SIGN_CERTIFICATE must be a certificate thumbprint.");
}

const args = certificate ? ["sign", "/sha1", certificate, "/fd", "SHA256", "/tr", timestamp, "/td", "SHA256"] : [];

function run(parameters) {
  const result = spawnSync(executable, parameters, {stdio: "inherit", windowsHide: true});
  if (result.status !== 0) throw result.error || new Error(`SignTool exited with ${result.status}`);
}

function sign(file) {
  if (!certificate) return;
  run([...args, file]);
  verify(file);
}

function verify(file) {
  if (certificate) run(["verify", "/pa", file]);
}

function innoArgs() {
  if (!certificate) return [];
  return ["/DSignBuild", `/slanShare=$q${executable}$q ${args.join(" ")} $f`];
}

module.exports = {sign, verify, innoArgs};
