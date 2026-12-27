const submit = document.querySelector("button");
const statusLine = document.querySelector("#status");
const code = document.querySelector("#code");
document.querySelector("#target").textContent = "分享方 · " + location.hostname;

submit.onclick = async () => {
  submit.disabled = true;
  code.hidden = true;
  statusLine.textContent = "正在申请…";
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  const ticket = Array.from(bytes, n => n.toString(16).padStart(2,"0")).join("");
  try {
    const until = Date.now() + 65000;
    let method = "POST";
    while (Date.now() < until) {
      const response = await fetch("/join", {method,headers:{"X-Join-Ticket":ticket},cache:"no-store"});
      const result = await response.json();
      if (result.url) return location.replace(result.url);
      if (!result.code) {
        statusLine.textContent = result.error || "申请已失效，请重新申请。";
        return;
      }
      code.textContent = result.code;
      code.hidden = false;
      statusLine.textContent = "请与分享方核对上方号码，等待对方允许加入。";
      method = "GET";
      await new Promise(resolve => setTimeout(resolve,1000));
    }
    statusLine.textContent = "等待超时，请重新申请。";
  } catch {
    statusLine.textContent = "无法连接，请确认分享仍在进行且两台设备在同一局域网。";
  } finally {
    submit.disabled = false;
    submit.textContent = "重新申请";
    code.hidden = true;
  }
};
