/* Araç Medya: navigasyon (Photon ile adres arama, Valhalla ile rota, Türkçe sesli tarif).
   index.html içindeki harita, konum ve dinleyiciler değişkenlerini kullanır. */
"use strict";
(function () {
  const PHOTON = "https://photon.komoot.io/api/";
  const VALHALLA = "https://valhalla1.openstreetmap.de/route";
  const g = (id) => document.getElementById(id);

  let rota = null;        // {nokta:[[lon,lat]], kum:[m], adim:[...], toplamM, toplamSn, hedef}
  let gidiyor = false, takip = true, takipZaman = 0;
  let sonIdx = 0, sapma = 0, sonYeniden = 0, sesAcik = depoOku("navSes", "1") === "1";
  const soylenen = new Set();

  /* ---------- yardımcılar ---------- */
  function polyline6(s) {
    const out = []; let i = 0, lat = 0, lon = 0;
    while (i < s.length) {
      for (const k of [0, 1]) {
        let b, sh = 0, r = 0;
        do { b = s.charCodeAt(i++) - 63; r |= (b & 31) << sh; sh += 5; } while (b >= 32);
        const d = (r & 1) ? ~(r >> 1) : (r >> 1);
        if (k === 0) lat += d; else lon += d;
      }
      out.push([lon / 1e6, lat / 1e6]);
    }
    return out;
  }
  const m2 = (a, b) => mesafe({ lat: a[1], lon: a[0] }, { lat: b[1], lon: b[0] });
  function mYazi(m) { return m < 1000 ? (m < 100 ? Math.max(10, Math.round(m / 10) * 10) : Math.round(m / 50) * 50) + " m" : sayi(m / 1000, m < 10000 ? 1 : 0) + " km"; }
  function sureYazi(sn) { const d = Math.round(sn / 60); return d < 60 ? d + " dk" : Math.floor(d / 60) + " sa " + (d % 60) + " dk"; }
  function saatYazi(sn) { return new Date(Date.now() + sn * 1000).toLocaleTimeString("tr-TR", { hour: "2-digit", minute: "2-digit" }); }
  function soyle(t) { if (!sesAcik || !t) return; if (window.AracMedya && AracMedya.soyle) AracMedya.soyle(t); else if (window.speechSynthesis) { const u = new SpeechSynthesisUtterance(t); u.lang = "tr-TR"; speechSynthesis.speak(u); } }
  function yon(a, b) { // derece, kuzeyden saat yönünde
    const r = Math.PI / 180, y = Math.sin((b.lon - a.lon) * r) * Math.cos(b.lat * r);
    const x = Math.cos(a.lat * r) * Math.sin(b.lat * r) - Math.sin(a.lat * r) * Math.cos(b.lat * r) * Math.cos((b.lon - a.lon) * r);
    return (Math.atan2(y, x) / r + 360) % 360;
  }
  // Valhalla manevra türü -> ok
  const OK = { 8: "↑", 7: "↑", 9: "↗", 10: "→", 11: "↘", 12: "↷", 13: "↶", 14: "↙", 15: "←", 16: "↖", 17: "↑", 18: "↗", 19: "↖", 20: "↗", 21: "↖", 22: "↑", 23: "↗", 24: "↖", 25: "⤨", 26: "⟳", 27: "⟳", 4: "⚑", 5: "⚑", 6: "⚑" };

  /* ---------- çıkış levhası ve şerit ipucu ---------- */
  // Valhalla tabela bilgisi (çıkış numarası/adı, "… yönüne") verir; Türkiye'de şerit verisi neredeyse
  // yok, bu yüzden şerit kısmı manevranın yönünden çıkarılan bir ipucudur (sağ/sol/orta).
  const SAG = [18, 20, 23, 37, 9], SOL = [19, 21, 24, 38, 16], ORTA = [17, 22];
  function isaretGoster(a, kalanAdim) {
    const el = g("nav-isaret"); if (!el) return;
    const s = a.sign || {}, yazi = (l) => (l || []).map((x) => x.text).filter(Boolean);
    const anahtar = (a.begin_shape_index || 0) + ":" + (kalanAdim < 2000 ? 1 : 0);
    if (el.dataset.k === anahtar) return;
    el.dataset.k = anahtar; el.innerHTML = "";
    const ekle = (cls, html) => { const d = document.createElement("span"); d.className = cls; d.innerHTML = html; el.appendChild(d); };
    const kac = (t) => String(t).replace(/[&<>]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;" }[c]));
    const no = yazi(s.exit_number_elements), ad = yazi(s.exit_name_elements), dal = yazi(s.exit_branch_elements), yon = yazi(s.exit_toward_elements);
    if (no.length) ekle("ck", "Çıkış " + kac(no[0]));
    else if (dal.length) ekle("ck", kac(dal[0]));
    if (ad.length) ekle("yn", kac(ad[0]));
    if (yon.length) ekle("yn", "→ " + kac(yon.slice(0, 3).join(" / ")));
    if ((a.type === 26) && a.roundabout_exit_count) ekle("ck", a.roundabout_exit_count + ". çıkış");
    // Şerit ipucu: yaklaşınca (2 km) göster
    if (kalanAdim < 2000) {
      const sag = SAG.includes(a.type), sol = SOL.includes(a.type), orta = ORTA.includes(a.type);
      if (sag || sol || orta) {
        const ok = sag ? "↗" : sol ? "↖" : "↑";
        const h = [0, 1, 2].map((i) => '<i class="' + ((sag && i === 2) || (sol && i === 0) || (orta && i === 1) ? "a" : "") + '">' + (((sag && i === 2) || (sol && i === 0)) ? ok : "↑") + "</i>").join("");
        ekle("sr", h + "&nbsp;" + (sag ? "Sağ şeride geç" : sol ? "Sol şeride geç" : "Ortada kal"));
      }
    }
  }

  /* ---------- arama ---------- */
  let araZaman = null, araNo = 0;
  g("nav-giris").addEventListener("input", () => {
    clearTimeout(araZaman);
    const q = g("nav-giris").value.trim();
    g("nav-temizle").style.display = q ? "flex" : "none";
    if (q.length < 3) { g("nav-sonuc").innerHTML = ""; return; }
    araZaman = setTimeout(() => ara(q), 450);
  });
  g("nav-giris").addEventListener("keydown", (e) => { if (e.key === "Enter") { clearTimeout(araZaman); ara(g("nav-giris").value.trim()); } });
  g("nav-temizle").onclick = () => { g("nav-giris").value = ""; g("nav-sonuc").innerHTML = ""; g("nav-temizle").style.display = "none"; };
  async function ara(q) {
    if (!q) return;
    const no = ++araNo, S = g("nav-sonuc");
    S.innerHTML = '<div class="nav-bilgi">Aranıyor…</div>';
    let u = PHOTON + "?limit=7&q=" + encodeURIComponent(q);
    if (konum) u += "&lat=" + konum.lat + "&lon=" + konum.lon;
    try {
      const r = await fetch(u); const j = await r.json();
      if (no !== araNo) return;
      const l = (j.features || []).map((f) => {
        const p = f.properties || {}, c = f.geometry.coordinates;
        const ad = p.name || [p.street, p.housenumber].filter(Boolean).join(" ") || p.city || "Konum";
        const alt = [p.street && p.name ? p.street : "", p.district, p.city || p.county, p.state].filter(Boolean).filter((v, i, a) => a.indexOf(v) === i).join(", ");
        return { ad, alt, lat: c[1], lon: c[0] };
      });
      if (!l.length) { S.innerHTML = '<div class="nav-bilgi">Bulunamadı</div>'; return; }
      S.innerHTML = "";
      l.forEach((y) => {
        const b = document.createElement("button"); b.type = "button"; b.className = "nav-oge";
        const uz = konum ? '<span class="nav-uz">' + mYazi(mesafe(konum, y)) + "</span>" : "";
        b.innerHTML = "<span><b></b><small></small></span>" + uz;
        b.querySelector("b").textContent = y.ad; b.querySelector("small").textContent = y.alt;
        b.onclick = () => { S.innerHTML = ""; g("nav-giris").blur(); git(y.lat, y.lon, y.ad); };
        S.appendChild(b);
      });
    } catch (e) { if (no === araNo) S.innerHTML = '<div class="nav-bilgi">Arama yapılamadı (internet?)</div>'; }
  }

  /* ---------- rota ---------- */
  async function rotaAl(bas, hedef) {
    const q = { locations: [{ lat: bas.lat, lon: bas.lon, ...(bas.yon != null ? { heading: Math.round(bas.yon), heading_tolerance: 60 } : {}) }, { lat: hedef.lat, lon: hedef.lon }],
      costing: "auto", units: "kilometers", directions_options: { language: "tr-TR", units: "kilometers" } };
    const r = await fetch(VALHALLA + "?json=" + encodeURIComponent(JSON.stringify(q)));
    if (!r.ok) throw new Error("rota " + r.status);
    const j = await r.json(), leg = j.trip.legs[0];
    const nokta = polyline6(leg.shape), kum = [0];
    for (let i = 1; i < nokta.length; i++) kum.push(kum[i - 1] + m2(nokta[i - 1], nokta[i]));
    return { nokta, kum, adim: leg.maneuvers, toplamM: kum[kum.length - 1], toplamSn: j.trip.summary.time, hedef };
  }
  function rotaCiz() {
    const veri = { type: "Feature", geometry: { type: "LineString", coordinates: rota ? rota.nokta : [] } };
    if (!harita) return;
    const kur = () => {
      if (harita.getSource("rota")) { harita.getSource("rota").setData(veri); return; }
      harita.addSource("rota", { type: "geojson", data: veri });
      harita.addLayer({ id: "rota-kenar", type: "line", source: "rota", layout: { "line-cap": "round", "line-join": "round" }, paint: { "line-color": "#0B3D3A", "line-width": 13 } });
      harita.addLayer({ id: "rota", type: "line", source: "rota", layout: { "line-cap": "round", "line-join": "round" }, paint: { "line-color": "#3DDBC4", "line-width": 8 } });
    };
    if (harita.isStyleLoaded()) kur(); else harita.once("load", kur);
  }
  window.navRotaCiz = () => { if (rota) rotaCiz(); };
  let hedefIsaret = null;
  async function git(lat, lon, ad) {
    // Harita sekmesine geç
    const hb = document.querySelector('nav button[data-s="harita"]'); if (hb) hb.click();
    if (!konum) { bilgi("Konum bekleniyor…"); return; }
    bilgi("Rota hesaplanıyor…");
    try {
      rota = await rotaAl(konum, { lat, lon, ad });
    } catch (e) { bilgi("Rota bulunamadı. İnternet bağlantısını kontrol et."); return; }
    bilgi("");
    rotaCiz();
    if (harita) {
      if (hedefIsaret) hedefIsaret.remove();
      const el = document.createElement("div"); el.className = "nav-hedef"; el.textContent = "⚑";
      hedefIsaret = new maplibregl.Marker({ element: el, anchor: "bottom" }).setLngLat([lon, lat]).addTo(harita);
      const b = new maplibregl.LngLatBounds(); rota.nokta.forEach((c) => b.extend(c));
      harita.fitBounds(b, { padding: { top: 90, bottom: 150, left: 60, right: 90 }, duration: 600, pitch: 0, bearing: 0 });
    }
    g("on-ad").textContent = ad || "Hedef";
    g("on-bilgi").textContent = mYazi(rota.toplamM) + " · " + sureYazi(rota.toplamSn) + " · varış " + saatYazi(rota.toplamSn);
    g("nav-onizle").hidden = false; g("nav-ara").hidden = true;
  }
  window.navGit = git;

  function baslat() {
    if (!rota) return;
    gidiyor = true; takip = true; sonIdx = 0; sapma = 0; soylenen.clear(); if (g("nav-isaret")) { g("nav-isaret").dataset.k = ""; g("nav-isaret").innerHTML = ""; }
    g("nav-onizle").hidden = true; g("nav-ust").hidden = false; g("nav-alt").hidden = false; g("nav-ara").hidden = true;
    document.body.classList.add("navda");
    const ilk = rota.adim[0];
    soyle((ilk && ilk.verbal_pre_transition_instruction) || "Rota başladı");
    soylenen.add(0);
    if (konum) guncelle(konum, null);
    depoYaz("navSon", JSON.stringify(rota.hedef));
  }
  function bitir(varildi) {
    gidiyor = false; rota = null; rotaCiz();
    if (hedefIsaret) { hedefIsaret.remove(); hedefIsaret = null; }
    g("nav-ust").hidden = true; g("nav-alt").hidden = true; g("nav-onizle").hidden = true; g("nav-ara").hidden = false;
    document.body.classList.remove("navda");
    if (harita) harita.easeTo({ pitch: 0, bearing: 0, duration: 500 });
    if (varildi) soyle("Hedefe vardınız");
  }
  g("on-basla").onclick = baslat;
  g("on-vazgec").onclick = () => bitir(false);
  g("nav-bitir").onclick = () => bitir(false);
  function sesCiz() { g("nav-ses").textContent = sesAcik ? "🔊" : "🔇"; }
  g("nav-ses").onclick = () => { sesAcik = !sesAcik; depoYaz("navSes", sesAcik ? "1" : "0"); sesCiz(); };
  sesCiz();
  function bilgi(t) { const d = g("harita-durum"); d.textContent = t; d.style.display = t ? "block" : "none"; }

  /* ---------- yolda ---------- */
  function enYakin(k) {
    // Son bilinen noktanın biraz gerisinden ileriye bak
    let en = Infinity, idx = sonIdx;
    const bas = Math.max(0, sonIdx - 5), son = Math.min(rota.nokta.length - 1, sonIdx + 300);
    for (let i = bas; i <= son; i++) {
      const d = mesafe(k, { lat: rota.nokta[i][1], lon: rota.nokta[i][0] });
      if (d < en) { en = d; idx = i; }
    }
    return { idx, d: en };
  }
  let yenidenHesap = false;
  async function yenidenRota(k) {
    if (yenidenHesap || Date.now() - sonYeniden < 15000) return;
    yenidenHesap = true; sonYeniden = Date.now();
    soyle("Rota yeniden hesaplanıyor");
    try {
      const h = rota.hedef;
      rota = await rotaAl(k, h); sonIdx = 0; sapma = 0; soylenen.clear(); if (g("nav-isaret")) g("nav-isaret").dataset.k = ""; rotaCiz();
    } catch (e) { /* bir sonraki konumda tekrar denenir */ }
    yenidenHesap = false;
  }
  function guncelle(k, onceki) {
    if (!gidiyor || !rota) return;
    if (onceki && mesafe(onceki, k) > 3) k.yon = yon(onceki, k);
    const y = enYakin(k);
    sonIdx = y.idx;
    // Rotadan çıktı mı? (konum doğruluğunu da hesaba kat)
    if (y.d > Math.max(60, (k.dogruluk || 0) * 1.5)) { if (++sapma >= 3) yenidenRota(k); } else sapma = 0;
    // Sıradaki manevra
    let ai = rota.adim.findIndex((a) => a.begin_shape_index > sonIdx);
    if (ai < 0) ai = rota.adim.length - 1;
    const a = rota.adim[ai];
    const kalanAdim = Math.max(0, rota.kum[Math.min(a.begin_shape_index, rota.kum.length - 1)] - rota.kum[sonIdx]);
    const kalan = Math.max(0, rota.toplamM - rota.kum[sonIdx]);
    g("nav-ok").textContent = OK[a.type] || "↑";
    g("nav-m").textContent = mYazi(kalanAdim);
    g("nav-t").textContent = a.instruction || "";
    isaretGoster(a, kalanAdim);
    try { localStorage.setItem("navAnlik", JSON.stringify({ m: g("nav-m").textContent, t: a.instruction || "", ok: g("nav-ok").textContent, z: Date.now() })); } catch (e) {}
    const sn = rota.toplamSn * (kalan / Math.max(1, rota.toplamM));
    g("nav-kalan").textContent = mYazi(kalan);
    g("nav-sure").textContent = sureYazi(sn);
    g("nav-varis").textContent = saatYazi(sn);
    // Sesli tarif: önce uzaktan uyarı, sonra dönüşe yakın asıl tarif
    const hiz = Math.max(k.hiz || 0, 8);
    const uyar = Math.max(400, hiz * 25), yakin = Math.max(70, hiz * 8);
    if (kalanAdim <= uyar && kalanAdim > yakin * 1.6 && !soylenen.has(ai + "u") && a.verbal_transition_alert_instruction) {
      soylenen.add(ai + "u"); soyle(mYazi(kalanAdim).replace(" m", " metre").replace(" km", " kilometre") + " sonra " + a.verbal_transition_alert_instruction.replace(/\.$/, ""));
    }
    if (kalanAdim <= yakin && !soylenen.has(ai)) { soylenen.add(ai); soyle(a.verbal_pre_transition_instruction || a.instruction); }
    // Varış
    if ([4, 5, 6].includes(a.type) && kalan < 35) { bitir(true); return; }
    // Kamera
    // Harita gizliyken (başka sekme) kamera oynatılmaz: sıfır boyutlu haritada kamera bozulup boş kalıyordu
    if (harita && takip && Date.now() > takipZaman && harita.getContainer().offsetWidth > 0) {
      harita.easeTo({ center: [k.lon, k.lat], zoom: hiz > 22 ? 15.5 : 16.5, pitch: 50, bearing: k.yon != null ? k.yon : harita.getBearing(), duration: 900 });
    }
  }
  dinleyiciler.push(guncelle);
  // Haritayı elle kaydırınca takip 12 sn durur; ◎ ile hemen devam eder
  function takipKur() {
    if (!harita) return;
    ["dragstart", "zoomstart"].forEach((e) => harita.on(e, (ev) => { if (ev.originalEvent && gidiyor) takipZaman = Date.now() + 12000; }));
    const b = g("btn-konum"), eski = b.onclick;
    b.onclick = () => { takipZaman = 0; if (gidiyor && konum) guncelle(konum, null); else if (eski) eski(); };
  }
  if (harita) takipKur();

  /* ---------- kısayollar: ev / son gidilen ---------- */
  function kisaCiz() {
    const S = g("nav-kisa"); S.innerHTML = "";
    const son = json(depoOku("navSon", "null"), null), ev = json(depoOku("navEv", "null"), null);
    // Daha önce kaydedilmiş evi Java tarafına da bildir (selamdaki eve dönüş hatırlatması)
    if (ev && window.AracMedya && AracMedya.evKaydet) AracMedya.evKaydet(ev.lat, ev.lon);
    const ekle = (yazi, f) => { const b = document.createElement("button"); b.type = "button"; b.textContent = yazi; b.onclick = f; S.appendChild(b); };
    if (ev) ekle("⌂ Ev", () => git(ev.lat, ev.lon, "Ev"));
    else ekle("⌂ Evi kaydet", () => { if (!konum) { bilgi("Konum bekleniyor…"); setTimeout(() => bilgi(""), 2000); return; } depoYaz("navEv", JSON.stringify({ lat: konum.lat, lon: konum.lon })); if (window.AracMedya && AracMedya.evKaydet) AracMedya.evKaydet(konum.lat, konum.lon); bilgi("Bulunduğun yer ev olarak kaydedildi"); setTimeout(() => bilgi(""), 2500); kisaCiz(); });
    if (son && son.ad) ekle("↺ " + son.ad, () => git(son.lat, son.lon, son.ad));
  }
  kisaCiz();

  /* Ana ekrandan "#ev" (eve git) ya da "#ara" (adres ara) ile açılınca */
  // Sesli komut: "Abant'a götür" -> en uygun sonucu bul, rotayı göster ve 4 sn sonra başlat
  async function sesliGit(q) {
    const hb = document.querySelector('nav button[data-s="harita"]'); if (hb) hb.click();
    bilgi(q + " aranıyor…");
    const bekle = () => new Promise((r) => { const d = () => konum ? r() : setTimeout(d, 600); d(); });
    await bekle();
    const dene = async (s) => {
      const r = await fetch(PHOTON + "?limit=5&q=" + encodeURIComponent(s) + "&lat=" + konum.lat + "&lon=" + konum.lon);
      const j = await r.json(); return (j.features || [])[0];
    };
    let f = null;
    try { f = await dene(q); if (!f && q.length > 5) f = await dene(q.replace(/(n[ıiuü]n|[ıiuü]n|[ıiuü])$/, "")); } catch (e) {}
    if (!f) { bilgi("\"" + q + "\" bulunamadı"); soyle(q + " bulunamadı"); setTimeout(() => bilgi(""), 4000); return; }
    const p = f.properties || {}, c = f.geometry.coordinates;
    const ad = p.name || [p.street, p.housenumber].filter(Boolean).join(" ") || p.city || q;
    await git(c[1], c[0], ad);
    if (!rota) return;
    soyle(ad + ", " + mYazi(rota.toplamM).replace(" km", " kilometre").replace(" m", " metre") + ", " + sureYazi(rota.toplamSn).replace(" dk", " dakika").replace(" sa ", " saat ") + ". Rota başlıyor.");
    g("on-basla").textContent = "Başlat (4)";
    let n = 4; const z = setInterval(() => {
      if (g("nav-onizle").hidden) { clearInterval(z); g("on-basla").textContent = "Başlat"; return; }
      if (--n <= 0) { clearInterval(z); g("on-basla").textContent = "Başlat"; baslat(); } else g("on-basla").textContent = "Başlat (" + n + ")";
    }, 1000);
  }

  function hashBak() {
    const h = decodeURIComponent(location.hash.slice(1)).replace(/~\d+$/, "");
    if (h.startsWith("git:")) { sesliGit(h.slice(4)); return; }
    if (h === "ara") { setTimeout(() => g("nav-giris").focus(), 300); }
    else if (h === "ev") {
      const ev = json(depoOku("navEv", "null"), null);
      if (!ev) { bilgi("Önce evdeyken \"Evi kaydet\"e bas"); setTimeout(() => bilgi(""), 3500); return; }
      const dene = () => { if (konum) git(ev.lat, ev.lon, "Ev"); else setTimeout(dene, 700); };
      dene();
    }
  }
  window.addEventListener("hashchange", hashBak); hashBak();
})();
