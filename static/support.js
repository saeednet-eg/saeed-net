/* نزّلها — support chat widget (no third-party service) */
(function () {
  var EMAIL = window.SUPPORT_EMAIL || "egypttelcome@gmail.com";
  var API_THREAD = "/api/support/thread";
  var API_SEND = "/api/support/send";
  var lastId = 0, open = false, poll = null, started = false, known = {};

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }

  var css = document.createElement("style");
  css.textContent = [
    "#snChatBtn{position:fixed;left:16px;bottom:16px;z-index:9998;width:56px;height:56px;border-radius:50%;",
    "border:none;background:#c9f24d;color:#0a0a0a;font-size:23px;line-height:1;cursor:pointer;",
    "box-shadow:0 6px 22px rgba(0,0,0,.55);display:flex;align-items:center;justify-content:center;font-family:inherit}",
    "#snChatBtn:active{transform:scale(.96)}",
    "#snChat{position:fixed;left:12px;bottom:82px;z-index:9999;width:calc(100% - 24px);max-width:380px;",
    "height:min(72vh,520px);background:#0a0a0a;border:1px solid #1d1d1d;border-radius:14px;",
    "display:none;flex-direction:column;overflow:hidden;box-shadow:0 14px 44px rgba(0,0,0,.7);",
    "font-family:-apple-system,BlinkMacSystemFont,'SF Arabic','Segoe UI',Tahoma,Arial,sans-serif;direction:rtl}",
    "#snChat.open{display:flex}",
    "#snChat .hd{display:flex;align-items:center;gap:8px;padding:12px 14px;border-bottom:1px solid #171717;background:#0d0d0d}",
    "#snChat .hd b{font-size:14.5px;color:#fff}",
    "#snChat .hd .st{font-size:11px;color:#8b8b8b}",
    "#snChat .hd button{margin-inline-start:auto;background:none;border:none;color:#8b8b8b;font-size:19px;cursor:pointer;padding:0 2px}",
    "#snBody{flex:1;overflow-y:auto;padding:12px 12px 6px}",
    "#snBody .m{margin:0 0 9px;max-width:86%}",
    "#snBody .m .b{padding:9px 11px;border-radius:10px;font-size:13.5px;line-height:1.6;white-space:pre-wrap;word-break:break-word}",
    "#snBody .m.v .b{background:#161616;color:#e8e8e8;border:1px solid #202020}",
    "#snBody .m.o .b{background:#c9f24d;color:#0a0a0a}",
    "#snBody .m.o{margin-inline-start:auto}",
    "#snBody .t{font-size:10px;color:#4f4f4f;margin-top:2px}",
    "#snHint{font-size:11.5px;color:#6f6f6f;padding:0 12px 6px;line-height:1.5}",
    "#snFoot{border-top:1px solid #171717;padding:10px 12px 12px;background:#0d0d0d}",
    "#snName{width:100%;margin-bottom:8px;padding:9px 10px;background:#131313;border:1px solid #222;",
    "border-radius:8px;color:#eee;font-size:13px;font-family:inherit;outline:none;display:none}",
    "#snRow{display:flex;gap:8px;align-items:flex-end}",
    "#snText{flex:1;min-height:40px;max-height:96px;padding:10px;background:#131313;border:1px solid #222;",
    "border-radius:8px;color:#eee;font-size:13.5px;font-family:inherit;resize:none;outline:none}",
    "#snSend{background:#c9f24d;color:#0a0a0a;border:none;border-radius:8px;padding:11px 14px;",
    "font-weight:800;font-size:13px;font-family:inherit;cursor:pointer}",
    "#snSend[disabled]{opacity:.45;cursor:default}",
    "#snErr{color:#ff6b6b;font-size:11.5px;padding:4px 12px 0;display:none}"
  ].join("");
  document.head.appendChild(css);

  var btn = el("button", "", "💬");
  btn.id = "snChatBtn";
  btn.type = "button";
  btn.setAttribute("aria-label", "الدعم الفني");
  btn.onclick = function () { open ? close() : show(); };

  var panel = el("div");
  panel.id = "snChat";
  panel.setAttribute("role", "dialog");
  panel.innerHTML =
    '<div class="hd"><div><b>دعم فني</b><div class="st">هنرد عليك هنا في نفس الشات</div></div>' +
    '<button type="button" aria-label="إغلاق">×</button></div>' +
    '<div id="snBody"></div>' +
    '<div id="snErr"></div>' +
    '<div id="snHint">لو الشات وقف، ابعتلنا على <a href="mailto:' + EMAIL + '" style="color:#c9f24d">' + EMAIL + '</a></div>' +
    '<div id="snFoot"><input id="snName" type="text" maxlength="40" placeholder="اسمك (اختياري)">' +
    '<div id="snRow"><textarea id="snText" maxlength="2000" placeholder="اكتب رسالتك…"></textarea>' +
    '<button id="snSend" type="button">إرسال</button></div></div>';

  function mount() {
    document.body.appendChild(btn);
    document.body.appendChild(panel);
    panel.querySelector(".hd button").onclick = close;
    document.getElementById("snSend").onclick = send;
    document.getElementById("snText").addEventListener("keydown", function (e) {
      if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); send(); }
    });
  }

  function render(list) {
    var body = document.getElementById("snBody");
    (list || []).forEach(function (m) {
      if (known[m.id]) return;
      known[m.id] = 1;
      if (m.id > lastId) lastId = m.id;
      var d = el("div", "m " + (m.from === "owner" ? "o" : "v"));
      d.appendChild(el("div", "b", m.body));
      d.appendChild(el("div", "t", (m.from === "owner" ? "الدعم" : "أنت") + " · " + m.at));
      body.appendChild(d);
    });
    body.scrollTop = body.scrollHeight;
  }

  function showError(msg) {
    var e = document.getElementById("snErr");
    if (!msg) { e.style.display = "none"; return; }
    e.textContent = msg; e.style.display = "block";
  }

  function fetchThread() {
    return fetch(API_THREAD + "?after=" + lastId, { credentials: "same-origin" })
      .then(function (r) { return r.json(); })
      .then(function (d) {
        if (!d || !d.ok) return;
        if (!d.logged_in && !d.name) document.getElementById("snName").style.display = "block";
        if (d.name) document.getElementById("snName").style.display = "none";
        render(d.messages);
      })
      .catch(function () {});
  }

  function show() {
    open = true; panel.classList.add("open"); btn.style.display = "none";
    if (!started) { started = true; fetchThread(); }
    poll = setInterval(fetchThread, 4000);
    setTimeout(function () { document.getElementById("snText").focus(); }, 120);
  }

  function close() {
    open = false; panel.classList.remove("open"); btn.style.display = "flex";
    if (poll) { clearInterval(poll); poll = null; }
  }

  function send() {
    var text = document.getElementById("snText").value.trim();
    var name = document.getElementById("snName").value.trim();
    if (!text) return;
    var b = document.getElementById("snSend");
    b.disabled = true; showError("");
    fetch(API_SEND, {
      method: "POST", credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ body: text, name: name })
    }).then(function (r) { return r.json(); })
      .then(function (d) {
        b.disabled = false;
        if (!d.ok) { showError(d.error || "مش قادر أبعت دلوقتي."); return; }
        document.getElementById("snText").value = "";
        if (d.name) document.getElementById("snName").style.display = "none";
        render(d.messages);
      })
      .catch(function () { b.disabled = false; showError("مش قادر أبعت دلوقتي، جرّب تاني."); });
  }

  function boot() { mount(); if (location.pathname === "/support") show(); }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", boot);
  else boot();
})();
