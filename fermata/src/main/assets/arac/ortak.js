"use strict";
/* Araç Medya: bütün ekranlarda ortak parçalar — sol şerit, saat, gece teması, logolar. */
const K = window.AracMedya || null;

const SIMGE = {
  ana: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
  tv: '<rect x="2" y="7" width="20" height="14" rx="2"/><path d="m7 2 5 5 5-5"/>',
  radyo: '<path d="M4.9 19.1a10 10 0 0 1 0-14.2M19.1 4.9a10 10 0 0 1 0 14.2M7.8 16.2a6 6 0 0 1 0-8.4M16.2 7.8a6 6 0 0 1 0 8.4"/><circle cx="12" cy="12" r="2"/>',
  youtube: '<rect x="2" y="5" width="20" height="14" rx="4"/><path d="m10 9 5 3-5 3z"/>',
  harita: '<path d="M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 0 1 16 0z"/><circle cx="12" cy="10" r="3"/>',
  ayarlar: '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M4.2 4.2l2.1 2.1M17.7 17.7l2.1 2.1M2 12h3M19 12h3M4.2 19.8l2.1-2.1M17.7 6.3l2.1-2.1"/>',
  mik: '<rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v4"/>',
  geri: '<path d="M15 18 9 12l6-6"/>',
  kalp: '<path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8L12 21l8.8-8.6a5.5 5.5 0 0 0 0-7.8z"/>',
  onceki: '<path d="M19 20 9 12l10-8zM5 4h2v16H5z"/>',
  sonraki: '<path d="m5 4 10 8-10 8zM17 4h2v16h-2z"/>'
};
function svg(ad, boyut, dolu) {
  const b = boyut || 24;
  return dolu
    ? '<svg width="' + b + '" height="' + b + '" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">' + SIMGE[ad] + '</svg>'
    : '<svg width="' + b + '" height="' + b + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + SIMGE[ad] + '</svg>';
}
const DURAKLAT_SVG = '<svg width="100%" height="100%" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>';
const OYNAT_SVG = '<svg width="100%" height="100%" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M7 4v16l13-8z"/></svg>';

/* ---------- sol şerit ---------- */
const RAY = [
  ["ana", "Ana", "ana.html"], ["tv", "TV", "tv.html"], ["radyo", "Radyo", "radyo.html"],
  ["youtube", "YouTube", "youtube.html"], ["harita", "Harita", "index.html"], ["ayarlar", "Ayarlar", "ayarlar.html"]
];
function git(adres) {
  // Ana ekrandan açılan bölüm geri tuşuyla ana ekrana döner; bölümler arası geçiş geçmişi büyütmez
  const ana = /ana\.html/.test(location.pathname);
  if (ana) location.href = adres; else location.replace(adres);
}
/* Yan yana görünümde (iframe içinde): ana ekran, TV, Radyo, YouTube ve çalan sol yarıda açılır
 * (harita sağda kalır); diğer sayfalar bütün ekranda */
const YAN = window.top !== window;
const YAN_ICINDE = /^(ana|tv|radyo|youtube|calan)\.html/;
function sayfaGit(u) { (YAN && !YAN_ICINDE.test(u) ? window.top : window).location.href = u; }
/* Video önizlemesi: çerçeve içindeysek konum bütün sayfaya göre kaydırılır */
function kMini(x, y, g, h) {
  if (!K || !K.mini) return;
  if (YAN && g > 0 && window.frameElement) { const f = window.frameElement.getBoundingClientRect(); x += f.left; y += f.top; }
  K.mini(x, y, g, h);
}
function rayKur(aktif) {
  if (YAN) return; // iframe içinde şerit yok
  const r = document.createElement("aside");
  r.id = "ray";
  r.setAttribute("aria-label", "Ana menü");
  RAY.forEach(([k, ad, adres]) => {
    const b = document.createElement("button");
    b.className = "r" + (k === aktif ? " aktif" : "");
    b.setAttribute("aria-label", ad);
    b.innerHTML = svg(k, 26) + "<span>" + ad + "</span>";
    b.onclick = () => {
      if (k === aktif) return;
      if (adres) git(adres); else if (K) K.ac(k, "");
    };
    r.appendChild(b);
  });
  const bos = document.createElement("div"); bos.className = "bosluk"; r.appendChild(bos);
  const m = document.createElement("button");
  m.className = "mik"; m.setAttribute("aria-label", "Sesli komut");
  m.innerHTML = svg("mik", 26);
  m.onclick = () => { if (K) K.ac("ses", ""); };
  r.appendChild(m);
  document.body.prepend(r);
  document.body.classList.add("rayli");
}

/* ---------- Geri ve Ana ekran düğmeleri ---------- */
const GERI_SVG = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M19 12H5M11 6l-6 6 6 6"/></svg>';
const EV_SVG = '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 11l9-7 9 7"/><path d="M5 10v10h5v-6h4v6h5V10"/></svg>';
function geriGit() { if (history.length > 1) history.back(); else sayfaGit("ana.html"); }
function gezintiDugmeleri() {
  const d = document.createElement("div"); d.className = "gezinti";
  const g = document.createElement("button"); g.type = "button"; g.setAttribute("aria-label", "Geri"); g.innerHTML = GERI_SVG; g.onclick = geriGit;
  const e = document.createElement("button"); e.type = "button"; e.setAttribute("aria-label", "Ana ekran"); e.innerHTML = EV_SVG; e.onclick = () => sayfaGit("ana.html");
  d.append(g, e); return d;
}
function gezintiKur() {
  if (YAN || document.body.dataset.gezinti === "yok") return;
  const u = document.querySelector("header.ust");
  if (!u || u.querySelector(".gezinti, .geri, #geri")) return;
  u.prepend(gezintiDugmeleri());
}

/* ---------- saat ---------- */
/* Saatin yanında Wi-Fi işareti: telefon Wi-Fi'ye bağlıyken görünür (internet yoksa soluk ve çizili) */
const WIFI_SVG = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 8.8a15 15 0 0 1 20 0"/><path d="M5 12.5a10 10 0 0 1 14 0"/><path d="M8.5 16.1a5 5 0 0 1 7 0"/><circle cx="12" cy="19.6" r="1.2" fill="currentColor" stroke="none"/></svg>';
function agGoster() {
  let a = "yok";
  try { if (window.AracMedya && AracMedya.ag) a = AracMedya.ag(); } catch (e) {}
  document.querySelectorAll(".saat").forEach((e) => {
    let w = e.previousElementSibling;
    if (!w || !w.classList.contains("wifiIs")) {
      w = document.createElement("span"); w.className = "wifiIs";
      w.style.cssText = "display:inline-flex;align-items:center;margin-right:8px;vertical-align:middle;color:currentColor;flex:none";
      w.innerHTML = WIFI_SVG; e.parentNode.insertBefore(w, e);
    }
    const var_ = a === "wifi" || a === "wifi-yok";
    w.style.display = var_ ? "inline-flex" : "none";
    w.style.opacity = a === "wifi-yok" ? ".4" : "1";
    w.title = a === "wifi-yok" ? "Wi-Fi bağlı, internet yok" : "Wi-Fi bağlı";
  });
}
function saatKur() {
  const f = () => {
    const t = new Date().toLocaleTimeString("tr-TR", { hour: "2-digit", minute: "2-digit" });
    document.querySelectorAll(".saat").forEach((e) => { e.textContent = t; });
    agGoster();
  };
  f(); setInterval(f, 10000);
}

/* ---------- gece teması: Oto / Açık / Koyu ---------- */
function depoOku(k, v) { try { const x = localStorage.getItem(k); return x === null ? v : x; } catch (e) { return v; } }
function depoYaz(k, v) { try { localStorage.setItem(k, v); } catch (e) {} }
function temaGuncelle() {
  const secim = depoOku("tema", "oto");
  let gece;
  const KB = window.AracMedya;
  if (secim === "koyu") gece = true;
  else if (secim === "acik") gece = false;
  else if (secim === "arac" && KB && KB.geceModu) {
    // Arabanın kendi gece modu (farlar yanınca Android Auto geceye geçer)
    gece = KB.geceModu() === "gece";
  } else if (secim === "isik" && KB && KB.isik && KB.isik() >= 0) {
    // Telefonun ışık sensörü: 10 lüksün altı gece, 40'ın üstü gündüz (arada önceki hali korur)
    const l = KB.isik();
    const once = document.body.classList.contains("gece");
    gece = l < 10 ? true : l > 40 ? false : once;
  } else {
    const s = new Date();
    let g = null;
    try { g = JSON.parse(depoOku("gunes", "null")); } catch (e) {}
    if (g && g.gun === s.toDateString()) gece = s < new Date(g.dogus) || s > new Date(g.batis);
    else { const h = s.getHours(); gece = h >= 19 || h < 7; }
  }
  document.body.classList.toggle("gece", gece);
  // 1.9.96: yeni Metal görünümü bir kez varsayılan yapılır (sonra Ayarlar'dan değiştirilebilir)
  if (depoOku("metalGecis", "") !== "1") { depoYaz("gorunum", "metal"); depoYaz("metalGecis", "1"); }
  const gor = depoOku("gorunum", "metal");
  document.body.classList.toggle("kokpit", gor === "kokpit");
  document.body.classList.toggle("metal", gor === "metal");
  // Renk ve desen (altın varsayılan)
  const desen = depoOku("desen", "altin");
  if (desen && desen !== "altin") {
    if (!document.querySelector('link[href="desen.css"]')) {
      const l = document.createElement("link"); l.rel = "stylesheet"; l.href = "desen.css"; document.head.appendChild(l);
    }
    document.body.dataset.desen = desen;
  } else delete document.body.dataset.desen;
}

/* ---------- logolar ---------- */
const RENKLER = ["#5B3FD0", "#B3122E", "#137A5E", "#1E6FD9", "#C2410C", "#7C3AED", "#0F766E", "#BE185D", "#4D7C0F", "#9333EA", "#0369A1", "#B45309"];
function temizAd(ad) {
  return (ad || "").replace(/^\s*\d+\s*[.)-]\s*/, "").replace(/^(HD|FHD|UHD|4K|SD|HEVC|FEED|RAW|TR)\s*[:|]\s*/i, "").trim();
}
function kisalt(ad) {
  const k = temizAd(ad).replace(/[^\p{L}\p{N} ]/gu, "").trim().split(/\s+/);
  if (k.length === 1) return (k[0] || "?").slice(0, 3).toUpperCase();
  return (((k[0] || "")[0] || "") + ((k[1] || "")[0] || "")).toUpperCase();
}
function renk(ad) {
  let h = 0; for (const c of ad || "") h = (h * 31 + c.charCodeAt(0)) >>> 0;
  return RENKLER[h % RENKLER.length];
}
/* Logo kutusu: önce baş harfler görünür; resim yüklenirse üstüne gelir */
function logoKutu(ad, logo, boyut, yaricap, yaziBoyut) {
  const d = document.createElement("span");
  d.className = "logo";
  d.style.cssText = "width:" + boyut + "px;height:" + boyut + "px;border-radius:" + yaricap + "px;background:" + renk(ad) + ";font-size:" + (yaziBoyut || Math.round(boyut / 3.2)) + "px";
  d.textContent = kisalt(ad);
  // Listede logo yoksa ya da yüklenmezse kanal adından logo arşivine bak (tvlogolar.js)
  const yedek = (typeof tvLogo === "function") ? tvLogo(ad) : null;
  const dene = (adres, sonraki) => {
    if (!adres) return;
    const i = new Image();
    i.alt = "";
    i.onload = () => { if (i.naturalWidth > 8) d.appendChild(i); else if (sonraki) dene(sonraki, null); };
    i.onerror = () => { if (sonraki) dene(sonraki, null); };
    i.src = adres;
  };
  if (logo) dene(logo, yedek !== logo ? yedek : null); else dene(yedek, null);
  return d;
}

/* ---------- yardımcılar ---------- */
function json(s, v) { try { return JSON.parse(s); } catch (e) { return v; } }
function calanBilgi() { return (K && K.calan) ? json(K.calan(), { var: false }) : { var: false }; }

/* Sayfa açılışında: <body data-ray="tv"> */
document.addEventListener("DOMContentLoaded", () => {
  const a = document.body.dataset.ray;
  // Geri yüklenen yedekteki sayfa ayarları (bir kez uygulanır)
  try {
    const KB = window.AracMedya, s = KB && KB.yedekBekleyen ? KB.yedekBekleyen() : "";
    if (s) { const o = JSON.parse(s); for (const k in o) localStorage.setItem(k, o[k]); location.reload(); return; }
  } catch (e) {}
  if (YAN) document.body.classList.add("yan");
  // Araç / ışık temasında birkaç saniyede bir yeniden bak
  setInterval(() => { const t = depoOku("tema", "oto"); if (t === "arac" || t === "isik") temaGuncelle(); }, 4000);
  if (a) rayKur(a);
  gezintiKur();
  saatKur();
  temaGuncelle(); setInterval(temaGuncelle, 60000);
});

/* ---------- internetsiz sesli komut: dinlerken ekranın altında görünen kutu ---------- */
window.sesDurum = function (o) {
  let k = document.getElementById("sesKutu");
  if (!k) {
    const st = document.createElement("style");
    st.textContent = "#sesKutu{position:fixed;left:50%;bottom:22px;transform:translateX(-50%) translateY(20px);z-index:9000;min-width:min(420px,86vw);max-width:92vw;" +
      "background:rgba(14,20,40,.96);border:1px solid rgba(124,140,255,.45);border-radius:22px;padding:14px 20px;display:flex;align-items:center;gap:14px;" +
      "color:#EEF2FA;font-size:19px;font-weight:600;box-shadow:0 10px 40px rgba(0,0,0,.6);opacity:0;transition:opacity .2s,transform .2s}" +
      "#sesKutu.acik{opacity:1;transform:translateX(-50%)}" +
      "#sesKutu .dalga{display:flex;gap:4px;align-items:center;height:28px}#sesKutu .dalga i{width:5px;border-radius:3px;background:var(--vurgu,#3DDBC4);animation:sesDalga 1s ease-in-out infinite}" +
      "#sesKutu .dalga i:nth-child(2){animation-delay:.15s}#sesKutu .dalga i:nth-child(3){animation-delay:.3s}#sesKutu .dalga i:nth-child(4){animation-delay:.45s}" +
      "#sesKutu.durgun .dalga i{animation:none;height:6px}" +
      "@keyframes sesDalga{0%,100%{height:6px}50%{height:26px}}#sesKutu span{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}";
    document.head.appendChild(st);
    k = document.createElement("div"); k.id = "sesKutu"; k.setAttribute("role", "status");
    k.innerHTML = '<div class="dalga"><i></i><i></i><i></i><i></i></div><span></span>';
    k.onclick = () => { if (K && K.sesDurdur) K.sesDurdur(); k.classList.remove("acik"); };
    document.body.appendChild(k);
  }
  const yazi = k.querySelector("span");
  clearTimeout(window.__sesZ);
  k.classList.add("acik");
  k.classList.toggle("durgun", o.d !== "dinliyor" && o.d !== "kismi");
  if (o.d === "dinliyor") yazi.textContent = "Dinliyorum…";
  else if (o.d === "kismi") yazi.textContent = o.m;
  else {
    yazi.textContent = o.d === "tamam" ? "✓ " + o.m : o.d === "anlamadi" ? "Anlayamadım: " + o.m : o.d === "bos" ? "Bir şey duyamadım" : o.m;
    window.__sesZ = setTimeout(() => k.classList.remove("acik"), o.d === "tamam" ? 1800 : 3500);
  }
};

/* Asistan konuşma görseli */
(function () {
  if (window.top !== window || document.querySelector('script[src="asistan-gorsel.js"]')) return;
  const yukle = () => { const s = document.createElement("script"); s.src = "asistan-gorsel.js"; document.head.appendChild(s); };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", yukle); else yukle();
})();

/* Araç Medya klavyesi (araba ekranında Türkçe ekran klavyesi) */
(function () {
  if (document.querySelector('script[src="klavye.js"]')) return;
  const yukle = () => { const s = document.createElement("script"); s.src = "klavye.js"; document.head.appendChild(s); };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", yukle); else yukle();
})();
