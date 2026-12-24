"use strict";
/* Araç Medya klavyesi: Android Auto sürüşte kendi klavyesini kapatıyor ve ş, ğ harfi yok.
   Araba ekranında yazı kutusuna dokununca bu Türkçe klavye açılır. Bölünmüş ekrandaki ⌨ düğmesiyle
   gizli ekrandaki (ör. Yandex) kutuya da yazar. Ayarlar › "Araç Medya klavyesi" ile kapatılabilir. */
(function () {
  const K = window.AracMedya;
  if (!K || window.aracKlavye) return;
  let arabada = false;
  try { arabada = !!(K.arabada && K.arabada()); } catch (e) {}
  const acikMi = () => { try { return localStorage.getItem("aracKlavye") !== "kapali"; } catch (e) { return true; } };

  const HARF = [
    ["q", "w", "e", "r", "t", "y", "u", "ı", "o", "p", "ğ", "ü"],
    ["a", "s", "d", "f", "g", "h", "j", "k", "l", "ş", "i"],
    ["⇧", "z", "x", "c", "v", "b", "n", "m", "ö", "ç", "⌫"],
    ["123", ",", " ", ".", "⏎", "✕"]
  ];
  const SAYI = [
    ["1", "2", "3", "4", "5", "6", "7", "8", "9", "0"],
    ["-", "/", ":", ";", "(", ")", "₺", "&", "@", "\""],
    ["#+=", "'", "?", "!", "%", "*", "+", "=", "⌫"],
    ["abc", ",", " ", ".", "⏎", "✕"]
  ];
  const ISARET = [
    ["[", "]", "{", "}", "#", "^", "_", "\\", "|", "~"],
    ["<", ">", "€", "$", "£", "°", "·", "…", "«", "»"],
    ["123", "'", "?", "!", "%", "*", "+", "=", "⌫"],
    ["abc", ",", " ", ".", "⏎", "✕"]
  ];

  const st = document.createElement("style");
  st.textContent =
    "#akl{position:fixed;left:0;right:0;bottom:0;z-index:2147483000;display:none;flex-direction:column;gap:5px;" +
    "padding:6px 6px 8px;background:rgba(10,12,18,.97);border-top:1px solid rgba(255,255,255,.14);" +
    "box-shadow:0 -10px 30px rgba(0,0,0,.55);font-family:system-ui,sans-serif;user-select:none;-webkit-user-select:none;touch-action:manipulation}" +
    "#akl.acik{display:flex}" +
    "#akl .ust{display:flex;align-items:center;gap:8px;min-height:30px;padding:0 4px;color:#C9D2E3;font-size:15px}" +
    "#akl .ust b{flex:1;overflow:hidden;white-space:nowrap;text-overflow:ellipsis;color:#fff;font-weight:600}" +
    "#akl .ust small{color:#8E9AB3;white-space:nowrap}" +
    "#akl .sira{display:flex;gap:5px;justify-content:center}" +
    "#akl button{flex:1 1 0;min-width:0;height:clamp(34px,8.6vh,48px);border:0;border-radius:9px;background:rgba(255,255,255,.12);" +
    "color:#F2F4F8;font:600 clamp(16px,4.6vh,22px)/1 system-ui,sans-serif;padding:0;cursor:pointer}" +
    "#akl button:active,#akl button.bas{background:rgba(255,255,255,.32)}" +
    "#akl button.oz{background:rgba(255,255,255,.06);font-size:clamp(13px,3.6vh,17px)}" +
    "#akl button.bosluk{flex:5 1 0}" +
    "#akl button.giris{flex:1.6 1 0;background:#2F6BFF}" +
    "#akl button.buyuk{background:rgba(255,255,255,.35)}" +
    "#akl button.kilit{background:#F2C14E;color:#111}" +
    "body.akl-acik{padding-bottom:var(--akl-h,0px)}";
  document.head.appendChild(st);

  const kok = document.createElement("div");
  kok.id = "akl"; kok.setAttribute("role", "group"); kok.setAttribute("aria-label", "Araç Medya klavyesi");
  const ust = document.createElement("div"); ust.className = "ust";
  const yaziB = document.createElement("b"), notS = document.createElement("small");
  ust.appendChild(yaziB); ust.appendChild(notS);
  const govde = document.createElement("div"); govde.style.cssText = "display:flex;flex-direction:column;gap:5px";
  kok.appendChild(ust); kok.appendChild(govde);
  (document.body || document.documentElement).appendChild(kok);

  let hedef = null;      // input elemanı ya da "gizli"
  let katman = HARF, buyuk = 0; // 0 küçük, 1 tek seferlik büyük, 2 büyük kilidi
  let gizliYazi = "", sonShift = 0;

  function etiket(t) {
    if (t === " ") return "boşluk";
    if (t === "⏎") return hedef === "gizli" ? "Gir" : "Ara";
    return (buyuk && katman === HARF && t.length === 1) ? t.toLocaleUpperCase("tr") : t;
  }
  function ciz() {
    govde.innerHTML = "";
    katman.forEach((sira) => {
      const s = document.createElement("div"); s.className = "sira";
      sira.forEach((t) => {
        const b = document.createElement("button"); b.type = "button"; b.dataset.t = t;
        b.textContent = etiket(t);
        if (t === " ") b.className = "bosluk";
        else if (t === "⏎") b.className = "giris";
        else if (t === "⇧") b.className = buyuk === 2 ? "kilit" : buyuk ? "buyuk" : "oz";
        else if (t.length > 1 || t === "⌫" || t === "✕") b.className = "oz";
        s.appendChild(b);
      });
      govde.appendChild(s);
    });
  }
  function ustCiz() {
    if (hedef === "gizli") {
      yaziB.textContent = gizliYazi || "…";
      notS.textContent = "Sağdaki ekrana yazılıyor";
    } else if (hedef) {
      yaziB.textContent = hedef.value || hedef.placeholder || "";
      notS.textContent = "";
    }
  }
  function yukseklikAyarla() {
    const h = kok.getBoundingClientRect().height;
    document.body.style.setProperty("--akl-h", h + "px");
    if (hedef && hedef !== "gizli") try { hedef.scrollIntoView({ block: "nearest" }); } catch (e) {}
  }

  function ac(h) {
    if (h !== "gizli" && !acikMi()) return;
    if (h === "gizli") { gizliYazi = ""; }
    hedef = h; katman = HARF;
    buyuk = 0; sonShift = 0;
    ciz(); ustCiz();
    kok.classList.add("acik"); document.body.classList.add("akl-acik");
    requestAnimationFrame(yukseklikAyarla);
  }
  function kapat() {
    kok.classList.remove("acik"); document.body.classList.remove("akl-acik");
    if (hedef && hedef !== "gizli") try { hedef.blur(); } catch (e) {}
    hedef = null;
  }

  function girdiyeYaz(el, metin, sil) {
    let a = el.selectionStart, b = el.selectionEnd;
    if (a == null || b == null) { a = b = el.value.length; }
    let v = el.value;
    if (sil) {
      if (a === b && a > 0) a--;
      v = v.slice(0, a) + v.slice(b);
      el.value = v; el.setSelectionRange && el.setSelectionRange(a, a);
    } else {
      const max = el.maxLength > 0 ? el.maxLength : Infinity;
      if (v.length - (b - a) + metin.length > max) return;
      v = v.slice(0, a) + metin + v.slice(b);
      el.value = v;
      try { el.setSelectionRange(a + metin.length, a + metin.length); } catch (e) {}
    }
    el.dispatchEvent(new Event("input", { bubbles: true }));
  }
  function gir(el) {
    const o = { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true, cancelable: true };
    const iptal = !el.dispatchEvent(new KeyboardEvent("keydown", o));
    el.dispatchEvent(new KeyboardEvent("keypress", o));
    el.dispatchEvent(new KeyboardEvent("keyup", o));
    el.dispatchEvent(new Event("change", { bubbles: true }));
    if (!iptal && el.form) { try { el.form.requestSubmit ? el.form.requestSubmit() : el.form.submit(); } catch (e) {} }
  }

  function bas(t) {
    if (t === "✕") { kapat(); return; }
    if (t === "⇧") {
      const s = Date.now();
      buyuk = (buyuk === 0) ? ((s - sonShift < 400) ? 2 : 1) : (buyuk === 1 && s - sonShift < 400 ? 2 : 0);
      sonShift = s; ciz(); return;
    }
    if (t === "123") { katman = SAYI; ciz(); return; }
    if (t === "abc") { katman = HARF; ciz(); return; }
    if (t === "#+=") { katman = ISARET; ciz(); return; }
    if (!hedef) return;
    if (hedef === "gizli") {
      if (t === "⌫") { K.gizliYaz("sil", ""); gizliYazi = gizliYazi.slice(0, -1); }
      else if (t === " ") { K.gizliYaz("bosluk", ""); gizliYazi += " "; }
      else if (t === "⏎") { K.gizliYaz("giris", ""); gizliYazi = ""; kapat(); return; }
      else {
        const c = (buyuk && katman === HARF) ? t.toLocaleUpperCase("tr") : t;
        K.gizliYaz("k", c); gizliYazi += c;
      }
    } else {
      if (t === "⌫") girdiyeYaz(hedef, "", true);
      else if (t === "⏎") { const el = hedef; kapat(); gir(el); return; }
      else girdiyeYaz(hedef, (buyuk && katman === HARF) ? t.toLocaleUpperCase("tr") : t, false);
    }
    if (buyuk === 1 && t !== "⌫") { buyuk = 0; ciz(); }
    ustCiz();
  }

  // Dokunuş: odak yazı kutusunda kalsın (pointerdown varsayılanı engellenir)
  let basili = null;
  kok.addEventListener("pointerdown", (e) => {
    e.preventDefault();
    const b = e.target.closest("button"); if (!b) return;
    basili = b; b.classList.add("bas");
    bas(b.dataset.t);
    if (b.dataset.t === "⌫") {
      // basılı tutunca silmeye devam
      const t0 = setTimeout(function tekrar() {
        if (basili !== b) return;
        bas("⌫"); b._t = setTimeout(tekrar, 70);
      }, 450);
      b._t = t0;
    }
  });
  const birak = () => { if (basili) { basili.classList.remove("bas"); clearTimeout(basili._t); basili = null; } };
  kok.addEventListener("pointerup", birak); kok.addEventListener("pointercancel", birak); kok.addEventListener("pointerleave", birak);

  const YAZILIR = /^(text|search|url|email|tel|number|password|)$/;
  const uygun = (el) => el && ((el.tagName === "INPUT" && YAZILIR.test(el.type || "")) || el.tagName === "TEXTAREA") && !el.readOnly && !el.disabled;
  function isaretle(el) { if (uygun(el) && !el.hasAttribute("data-akl-yok")) el.setAttribute("inputmode", "none"); }

  if (arabada) {
    // Android Auto klavyesi açılmasın: yazı kutuları "inputmode=none"; bizim klavye açılır
    const tara = () => { if (acikMi()) document.querySelectorAll("input,textarea").forEach(isaretle); };
    tara();
    new MutationObserver(tara).observe(document.documentElement, { childList: true, subtree: true });
    document.addEventListener("focusin", (e) => {
      if (uygun(e.target) && acikMi() && !e.target.hasAttribute("data-akl-yok")) { isaretle(e.target); ac(e.target); }
    });
    document.addEventListener("pointerdown", (e) => {
      if (!kok.classList.contains("acik") || kok.contains(e.target)) return;
      if (hedef === "gizli") return;
      if (!uygun(e.target)) kapat();
    }, true);
  }

  window.aracKlavye = { ac, kapat };
})();
