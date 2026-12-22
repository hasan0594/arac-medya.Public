"use strict";
/* Araç Medya: TV kanalları, Türk Radyoları ve Favoriler listesi (aynı kod, farklı görünüm). */
(function () {
  const p = new URLSearchParams(location.search);
  const kaynak = p.get("k") || document.body.dataset.kaynak; // tv | radyo | fav
  const radyoGorunum = kaynak !== "tv";
  const BASLIK = { tv: "TV kanalları", radyo: "Türk Radyoları", fav: "Favoriler" };
  document.getElementById("baslik").textContent = BASLIK[kaynak];
  if (kaynak === "fav") document.body.dataset.ray = "fav";

  const izgara = document.getElementById("izgara");
  const ciplerEl = document.getElementById("cipler");
  const altEl = document.getElementById("altBaslik");
  const ara = document.getElementById("ara");
  let hepsi = [], grup = "Tümü", sorgu = "", gosterilen = 0, suzulmus = [];
  const PARCA = 120;

  function hamGrup(x) { return (x.grup || "").split(",")[0].trim(); }
  /* TV: kanal adına ve listedeki gruba bakarak düzenli kategoriler */
  const KAT = [
    ["Çocuk", /çocuk|cocuk|kids|cartoon|minika|disney|nick|baby|boomerang|düşyeri|cartoonito|jr\b|junior|zarok/],
    ["Spor", /spor|sport|bein|eurosport|tjk|nba|nfl|ufc|fb tv|gs tv|bjk tv|futbol|football|lig\b|golf|tennis|motor/],
    ["Haber", /haber|news|cnn|ntv|tele ?1|halk ?tv|sözcü|sozcu|ekol|bloomberg|ülke|ulke|tvnet|krt|flash|bbc|euronews|jazeera|tgrt|24\b|ulusal kanal|kanal ?b\b|benguturk|bengütürk|lider|szc|haberglobal|global|ekotürk|ekoturk/],
    ["Belgesel", /belgesel|documentary|discovery|nat ?geo|national geographic|history|animal|da ?vinci|viasat|explore|yaban|wild|planet/],
    ["Müzik", /müzik|muzik|music|kral|power ?(tv|türk|turk)?\b|number ?1|nr ?1|dream ?türk|dream ?turk|mtv|vh1|tatlıses|tatlises|hits|radyo/],
    ["Dini", /diyanet|semerkand|lalegül|lalegul|hilal|mekke|medine|kuran|kur'an|dost ?tv|rehber|meltem|berat|vav ?tv/],
    ["Film ve dizi", /film|sinema|movie|cinema|dizi|yeşilçam|yesilcam|series|aksiyon|komedi|drama|box ?office|fx\b|tlc|dmax|e2\b|cnbc-?e/],
    ["Ulusal", /^now\b|trt ?1\b|^trt\b|atv\b|show ?(tv|türk|turk)?\b|star ?tv|kanal ?d\b|fox|now ?tv|tv ?8|kanal ?7|beyaz|360|teve ?2|tv ?100|trt ?(2|avaz|kurdi|arabi|world|türk|turk)|a2\b|tv4|kanal ?6|ulusal/]
  ];
  const tvMi = kaynak === "tv";
  function grupAdi(x) {
    if (!tvMi) return hamGrup(x);
    if (x._kat) return x._kat;
    const ad = (x.ad || "").toLocaleLowerCase("tr"), g = hamGrup(x).toLocaleLowerCase("tr");
    let k = null;
    for (const [n, r] of KAT) if (r.test(ad)) { k = n; break; }
    if (!k) for (const [n, r] of KAT) if (r.test(g)) { k = n; break; }
    if (!k) k = /yerel|local|bölge|bolge|şehir|sehir/.test(g) ? "Yerel" : (hamGrup(x) || "Diğer");
    x._kat = k; return k;
  }
  const KAT_SIRA = ["Ulusal", "Haber", "Spor", "Film ve dizi", "Çocuk", "Belgesel", "Müzik", "Dini", "Yerel"];

  function ciplerKur() {
    const say = {};
    hepsi.forEach((x) => { const g = grupAdi(x); if (g) say[g] = (say[g] || 0) + 1; });
    const gruplar = Object.keys(say).sort((a, b) => {
      const ia = KAT_SIRA.indexOf(a), ib = KAT_SIRA.indexOf(b);
      if (tvMi && (ia >= 0 || ib >= 0)) return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
      return say[b] - say[a];
    }).slice(0, 16);
    const liste = ["Tümü"];
    if (kaynak !== "fav") liste.push("Favoriler");
    gruplar.forEach((g) => liste.push(g));
    ciplerEl.innerHTML = "";
    liste.forEach((g) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "cip" + (g === grup ? " secili" : "");
      b.textContent = g;
      b.onclick = () => { grup = g; ciplerKur(); suz(); };
      ciplerEl.appendChild(b);
    });
  }

  function suz() {
    const q = sorgu.toLocaleLowerCase("tr");
    suzulmus = hepsi.filter((x) => {
      if (grup === "Favoriler" && !x.fav) return false;
      if (grup !== "Tümü" && grup !== "Favoriler" && grupAdi(x) !== grup) return false;
      return !q || x.ad.toLocaleLowerCase("tr").includes(q);
    });
    izgara.innerHTML = ""; gosterilen = 0;
    if (!suzulmus.length) {
      izgara.innerHTML = '<p class="bos">' + (hepsi.length ? "Bu seçimde bir şey yok." :
        (kaynak === "fav" ? "Henüz favori yok. Bir kanala ya da radyoya basılı tutunca favorilere eklenir." :
          kaynak === "tv" ? "Kanal listesi bulunamadı. Ayarlar › IPTV listem'den liste ekleyebilirsin." : "Radyo listesi hazırlanıyor, biraz sonra tekrar bak.")) + "</p>";
      return;
    }
    dahaGoster();
  }

  function kart(x) {
    const b = document.createElement("button");
    b.type = "button";
    b.className = "oge" + (radyoGorunum ? " satir" : "");
    const logo = radyoGorunum ? logoKutu(x.ad, x.logo, 64, 16, 18) : logoKutu(x.ad, x.logo, 104, 16, 22);
    if (!radyoGorunum) { logo.style.width = "112px"; logo.style.height = "68px"; }
    b.appendChild(logo);
    const yazi = document.createElement("span");
    yazi.className = "yazi";
    const ad = document.createElement("span"); ad.className = "ad"; ad.textContent = temizAd(x.ad); yazi.appendChild(ad);
    if (radyoGorunum) {
      const alt = document.createElement("span"); alt.className = "alt2";
      alt.textContent = [grupAdi(x), x.alt].filter(Boolean).join(" · ") || (x.video ? "TV" : "Radyo");
      yazi.appendChild(alt);
    }
    b.appendChild(yazi);
    const k = document.createElement("span"); k.className = "kalp"; k.innerHTML = svg("kalp", 18, true);
    k.style.display = x.fav ? "block" : "none";
    b.appendChild(k);
    const no = document.createElement("span"); no.className = "no"; no.textContent = suzulmus.indexOf(x) + 1; b.appendChild(no);
    const oy = document.createElement("span"); oy.className = "oyn"; oy.textContent = x.video ? "OYNUYOR" : "ÇALIYOR"; b.appendChild(oy);
    b.dataset.id = x.id;
    // Kısa dokunuş: çal. Basılı tutma: favorilere ekle / çıkar.
    let zaman = null, uzun = false;
    b.addEventListener("pointerdown", () => { uzun = false; zaman = setTimeout(() => { uzun = true; favori(x, k); }, 650); });
    ["pointerup", "pointerleave", "pointercancel"].forEach((e) => b.addEventListener(e, () => clearTimeout(zaman)));
    b.addEventListener("contextmenu", (e) => e.preventDefault());
    b.addEventListener("click", () => { if (!uzun) cal(x); });
    return b;
  }

  function dahaGoster() {
    const eski = document.getElementById("daha"); if (eski) eski.remove();
    const son = Math.min(suzulmus.length, gosterilen + PARCA);
    for (let i = gosterilen; i < son; i++) izgara.appendChild(kart(suzulmus[i]));
    gosterilen = son;
    if (gosterilen < suzulmus.length) {
      const d = document.createElement("button");
      d.id = "daha"; d.type = "button"; d.className = "cip daha";
      d.textContent = "Daha fazla göster (" + (suzulmus.length - gosterilen) + ")";
      d.onclick = dahaGoster;
      izgara.appendChild(d);
    }
  }

  function favori(x, kalpEl) {
    if (!K) return;
    K.favori(x.id);
    x.fav = !x.fav;
    kalpEl.style.display = x.fav ? "block" : "none";
    if (navigator.vibrate) navigator.vibrate(30);
    bildir(x.fav ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
  }

  /* ---------- TV: solda önizleme oynatıcısı (arabada, yatay ekranda) ---------- */
  const panelli = kaynak === "tv" && K && K.mini && K.tamEkran && !YAN && !matchMedia("(max-width:700px) and (min-height:601px)").matches;
  let panel = null, miniAcik = false;
  if (panelli) {
    document.body.classList.add("panelli");
    panel = document.createElement("aside"); panel.id = "oniz";
    panel.innerHTML = '<div class="kutu" id="onizKutu"><span>Bir kanal seç</span></div>' +
      '<div class="ad"><b id="onizAd">TV</b><small id="onizAlt">Kanala dokun, burada oynasın</small></div>' +
      '<div class="dug"><button type="button" id="oOnceki" aria-label="Önceki kanal"></button><button type="button" class="ana" id="oOynat" aria-label="Oynat / duraklat"></button>' +
      '<button type="button" id="oSonraki" aria-label="Sonraki kanal"></button><button type="button" id="oTam" aria-label="Tam ekran"></button></div>';
    document.body.appendChild(panel);
    const S = (d) => '<svg width="22" height="22" viewBox="0 0 24 24" fill="currentColor">' + d + "</svg>";
    document.getElementById("oOnceki").innerHTML = S('<path d="M6 5h2v14H6zM20 5v14L9 12z"/>');
    document.getElementById("oSonraki").innerHTML = S('<path d="M16 5h2v14h-2zM4 5v14l11-7z"/>');
    document.getElementById("oTam").innerHTML = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/></svg>';
    document.getElementById("oOynat").onclick = () => { const c = calanBilgi(); K.kontrol(c.caliyor ? "duraklat" : "oynat"); setTimeout(panelGuncelle, 400); };
    document.getElementById("oSonraki").onclick = () => kanalAtla(1);
    document.getElementById("oOnceki").onclick = () => kanalAtla(-1);
    document.getElementById("oTam").onclick = tamEkran;
    document.getElementById("onizKutu").onclick = tamEkran;
  }
  function tamEkran() { const c = calanBilgi(); if (c.var && c.video) { K.mini(0, 0, 0, 0); miniAcik = false; K.tamEkran(); } }
  function kanalAtla(yon) {
    const c = calanBilgi(), l = suzulmus.length ? suzulmus : hepsi;
    let i = l.findIndex((x) => x.id === c.id);
    i = (i < 0 ? 0 : i + yon + l.length) % l.length;
    if (l[i]) cal(l[i]);
  }
  function miniYerlestir() {
    if (!panel) return;
    const c = calanBilgi(), kutu = document.getElementById("onizKutu");
    if (!document.hidden && c.var && c.video) {
      const r = kutu.getBoundingClientRect();
      K.mini(r.left, r.top, r.width, r.height); miniAcik = true;
    } else if (miniAcik) { K.mini(0, 0, 0, 0); miniAcik = false; }
  }
  function panelGuncelle() {
    if (!panel) return;
    const c = calanBilgi();
    document.getElementById("onizAd").textContent = c.var ? temizAd(c.ad) : "TV";
    document.getElementById("onizAlt").textContent = c.var ? (c.alt || (c.video ? "Canlı" : "Radyo")) : "Kanala dokun, burada oynasın";
    document.getElementById("oOynat").innerHTML = '<svg width="24" height="24" viewBox="0 0 24 24" fill="currentColor">' + (c.var && c.caliyor ? '<rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/>' : '<path d="M8 5v14l11-7z"/>') + "</svg>";
    miniYerlestir();
  }
  if (panel) {
    panelGuncelle(); setInterval(panelGuncelle, 2500);
    addEventListener("resize", () => setTimeout(miniYerlestir, 60));
    addEventListener("pagehide", () => K.mini(0, 0, 0, 0));
    document.addEventListener("visibilitychange", () => { if (document.hidden) { K.mini(0, 0, 0, 0); miniAcik = false; } else panelGuncelle(); });
    window.videoKapandi = () => setTimeout(panelGuncelle, 300);
  }

  function cal(x) {
    if (!K) return;
    if (panel && x.video) {
      // Önce küçük pencere yerine oturur, kanal orada başlar
      const r = document.getElementById("onizKutu").getBoundingClientRect();
      K.mini(r.left, r.top, r.width, r.height); miniAcik = true;
      K.cal(x.id);
      document.getElementById("onizAd").textContent = temizAd(x.ad);
      setTimeout(() => { panelGuncelle(); calanIsaretle(); }, 800);
      return;
    }
    K.cal(x.id);
    if (!x.video) setTimeout(() => { location.href = "calan.html"; }, 250);
  }

  function bildir(t) {
    const n = document.getElementById("bildirim");
    n.textContent = t; n.classList.add("acik");
    clearTimeout(n._z); n._z = setTimeout(() => n.classList.remove("acik"), 1800);
  }

  // Çalan öğeyi işaretle
  function calanIsaretle() {
    const c = calanBilgi();
    izgara.querySelectorAll(".oge").forEach((e) => e.classList.toggle("caliyor", !!c.var && e.dataset.id === c.id));
  }

  window.__liste = function (l) {
    if (!Array.isArray(l)) l = [];
    hepsi = l;
    try { if (l.length) localStorage.setItem("liste_" + kaynak, JSON.stringify(l)); } catch (e) {}
    altEl.textContent = l.length ? (l.length + (kaynak === "radyo" ? " istasyon" : kaynak === "tv" ? " kanal" : " öğe")) : "";
    ciplerKur(); suz(); calanIsaretle();
  };

  ara.addEventListener("input", () => { sorgu = ara.value.trim(); suz(); });

  // Önce son liste hemen görünür, sonra güncel liste gelir
  const onbellek = json(depoOku("liste_" + kaynak, "[]"), []);
  if (onbellek.length) window.__liste(onbellek);
  else izgara.innerHTML = '<p class="bos">Yükleniyor…</p>';
  if (K && K.liste) K.liste(kaynak, "__liste");
  setInterval(calanIsaretle, 3000);
})();
