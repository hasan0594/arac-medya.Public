/* Araç Medya – hız kadranı (0–180 km/s, 270°). Gösterge ve oynatıcı aynı kadranı kullanır.
 * kadranKur(svg, {p:"k", hiz:"hiz"}) svg'nin içini seçili görünümle çizer. Kimlikler: p+"Cizgi", p+"Yay" (r=128,
 * 270° = 603,2), p+"Ibre", p+"Sinir", p+"Alt" (yolculuk km), p+"Mod" (alt yazı), hız yazısı: hiz.
 * Görünüm localStorage "kadranStil": neon | klasik | spor | dijital. Kadrana dokununca sıradakine geçer. */
const KADRAN_STILLER = [["neon", "Neon"], ["klasik", "Klasik"], ["spor", "Spor"], ["dijital", "Dijital"]];
function kadranStil() {
  let s = "neon";
  try { s = localStorage.getItem("kadranStil") || "neon"; } catch (e) {}
  return KADRAN_STILLER.some((x) => x[0] === s) ? s : "neon";
}

const KADRAN_TEMA = {
  neon: { zemin: ["#0F1C33", "#070C17", "#03050A"], kenar: "rgba(70,150,255,.28)", halka: "#2E9BFF", kirmizi: "#FF3B4E",
    yay: ["#2E8BFF", "#36D6FF", "#8FF3FF"], bant: "rgba(120,170,255,.08)", cizgi: "rgba(225,240,255,.85)", ince: "rgba(150,195,255,.35)",
    rakam: "rgba(205,225,250,.78)", disk: ["#0D1A2E", "#04070E"], diskKenar: "rgba(90,175,255,.55)", yazi: "#F4F9FF", birim: "#8DB6E6", mod: "#36C8FF",
    ibre: "isik", adim: 10 },
  klasik: { zemin: ["#1D1D24", "#101015", "#08080B"], kenar: "#2C2C35", halka: null, kirmizi: "#FF2A2A",
    yay: ["#3DDBC4", "#F2C96A", "#FF2A2A"], bant: "rgba(255,255,255,.07)", cizgi: "rgba(255,255,255,.6)", ince: "rgba(255,255,255,.2)",
    rakam: "rgba(255,255,255,.55)", disk: ["#0C0C10", "#060608"], diskKenar: "rgba(242,201,106,.45)", yazi: "#FFFFFF", birim: "#9A98A3", mod: "#F2C96A",
    ibre: "cubuk", ibreRenk: "#FF2A2A", adim: 20 },
  spor: { zemin: ["#2A1410", "#120A08", "#060404"], kenar: "rgba(255,120,60,.35)", halka: "#FF7A2E", kirmizi: "#FF2A2A",
    yay: ["#FFB02E", "#FF6A2E", "#FF2A3A"], bant: "rgba(255,160,120,.08)", cizgi: "rgba(255,240,230,.9)", ince: "rgba(255,190,160,.35)",
    rakam: "rgba(255,230,215,.85)", disk: ["#1A0E0B", "#070404"], diskKenar: "rgba(255,120,60,.6)", yazi: "#FFF6F0", birim: "#E6A88A", mod: "#FF8A3D",
    ibre: "cubuk", ibreRenk: "#FFFFFF", adim: 20, karbon: true },
  dijital: { zemin: ["#08140F", "#040A08", "#020403"], kenar: "rgba(60,255,170,.22)", halka: null, kirmizi: "#FF3B4E",
    yay: ["#2BFF9A", "#E8FF3A", "#FF3B4E"], bant: "rgba(60,255,170,.07)", cizgi: "rgba(200,255,230,.6)", ince: "rgba(120,255,190,.2)",
    rakam: "rgba(180,255,220,.7)", disk: ["#061009", "#020403"], diskKenar: "rgba(60,255,170,.4)", yazi: "#DFFFEF", birim: "#6FD8A8", mod: "#2BFF9A",
    ibre: "yok", adim: 20, parcali: true }
};

function kadranKur(svg, o) {
  svg._kadran = o;
  const stil = kadranStil(), T = KADRAN_TEMA[stil];
  const p = o.p, R = (a) => a * Math.PI / 180, x = (r, a) => (160 + r * Math.cos(R(a))).toFixed(1), y = (r, a) => (160 + r * Math.sin(R(a))).toFixed(1);
  const aci = (v) => 135 + v / 180 * 270;
  let cz = "";
  for (let v = 0; v <= 180; v += 5) {
    const a = aci(v), buyuk = v % 10 === 0, kirmizi = v >= 140;
    if (T.parcali && !buyuk) continue;
    const r1 = buyuk ? 134 : 138, r2 = 145;
    cz += '<line x1="' + x(r1, a) + '" y1="' + y(r1, a) + '" x2="' + x(r2, a) + '" y2="' + y(r2, a) + '" stroke="' +
      (kirmizi ? (buyuk ? T.kirmizi : T.kirmizi + "99") : (buyuk ? T.cizgi : T.ince)) +
      '" stroke-width="' + (buyuk ? 2.2 : 1.2) + '" stroke-linecap="round"/>';
    if (v % T.adim === 0) cz += '<text x="' + x(111, a) + '" y="' + (+y(111, a) + 4).toFixed(1) + '" text-anchor="middle" font-size="' + (v >= 100 ? 10.5 : 11.5) +
      '" font-weight="700" fill="' + (kirmizi ? T.kirmizi : T.rakam) + '">' + v + "</text>";
  }
  const f = p + "F";
  let d = '<defs>' +
    '<radialGradient id="' + f + 'Ic" cx="50%" cy="45%" r="60%"><stop offset="0" stop-color="' + T.zemin[0] + '"/><stop offset=".7" stop-color="' + T.zemin[1] + '"/><stop offset="1" stop-color="' + T.zemin[2] + '"/></radialGradient>' +
    '<radialGradient id="' + f + 'Gb" cx="50%" cy="40%" r="60%"><stop offset="0" stop-color="' + T.disk[0] + '"/><stop offset="1" stop-color="' + T.disk[1] + '"/></radialGradient>' +
    '<linearGradient id="' + f + 'Yay" x1="0" y1=".5" x2="1" y2=".5" gradientTransform="rotate(-135 .5 .5)"><stop offset="0" stop-color="' + T.yay[0] + '"/><stop offset=".5" stop-color="' + T.yay[1] + '"/><stop offset=".85" stop-color="' + T.yay[2] + '"/></linearGradient>' +
    '<linearGradient id="' + f + 'Ibre" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="' + T.yay[1] + '" stop-opacity="0"/><stop offset="1" stop-color="#F4FDFF"/></linearGradient>' +
    '<filter id="' + f + 'Isik" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="3.2" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>' +
    '<filter id="' + f + 'Yumus" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="2" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>';
  if (T.karbon) d += '<pattern id="' + f + 'Kb" width="8" height="8" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><rect width="8" height="8" fill="#0B0807"/><rect width="4" height="8" fill="#15100E"/></pattern>';
  if (T.parcali) {
    // 54 parça: dolan bant bu maskenin içinden görünür
    let m = "";
    for (let i = 0; i < 54; i++) {
      const a1 = 135 + i * 5 + 0.8, a2 = a1 + 3.4;
      m += '<path d="M' + x(128, a1) + " " + y(128, a1) + " A128 128 0 0 1 " + x(128, a2) + " " + y(128, a2) + '" stroke="#fff" stroke-width="16" fill="none"/>';
    }
    d += '<mask id="' + f + 'Mask" maskUnits="userSpaceOnUse" x="0" y="0" width="320" height="320">' + m + "</mask>";
  }
  d += '</defs>';
  const genis = T.parcali ? 14 : 7;
  const maske = T.parcali ? ' mask="url(#' + f + 'Mask)"' : "";
  let h = d +
    '<circle cx="160" cy="160" r="156" fill="url(#' + f + 'Ic)" stroke="' + T.kenar + '" stroke-width="1.5"/>' +
    (T.karbon ? '<circle cx="160" cy="160" r="150" fill="url(#' + f + 'Kb)" opacity=".55"/>' : "") +
    (T.halka ? '<circle cx="160" cy="160" r="151" fill="none" stroke="' + T.halka + '" stroke-opacity=".55" stroke-width="2.5" stroke-dasharray="553.5 948.8" transform="rotate(135 160 160)" filter="url(#' + f + 'Yumus)"/>' +
      '<circle cx="160" cy="160" r="151" fill="none" stroke="' + T.kirmizi + '" stroke-width="3" stroke-dasharray="0 553.5 158.1 948.8" transform="rotate(135 160 160)" filter="url(#' + f + 'Isik)"/>' : "") +
    '<g id="' + p + 'Cizgi">' + cz + '</g>' +
    '<g' + maske + '><circle cx="160" cy="160" r="128" fill="none" stroke="' + T.bant + '" stroke-width="' + genis + '" stroke-dasharray="603.2 804.2" transform="rotate(135 160 160)"/>' +
    '<circle id="' + p + 'Yay" class="kYayi" cx="160" cy="160" r="128" fill="none" stroke="url(#' + f + 'Yay)" stroke-width="' + genis + '" stroke-linecap="' + (T.parcali ? "butt" : "round") + '" stroke-dasharray="0 804.2" transform="rotate(135 160 160)"' + (T.parcali ? "" : ' filter="url(#' + f + 'Isik)"') + '/></g>' +
    '<line id="' + p + 'Sinir" x1="160" y1="12" x2="160" y2="30" stroke="' + T.kirmizi + '" stroke-width="4" stroke-linecap="round" visibility="hidden" filter="url(#' + f + 'Yumus)"/>';
  // ibre
  if (T.ibre === "isik") h += '<g id="' + p + 'Ibre" class="kIbresi" style="transform-origin:160px 160px;transform:rotate(-135deg)">' +
    '<polygon points="157,72 163,72 161.2,16 158.8,16" fill="url(#' + f + 'Ibre)" filter="url(#' + f + 'Isik)"/>' +
    '<circle cx="160" cy="32" r="3.2" fill="#F2FDFF" filter="url(#' + f + 'Isik)"/></g>';
  else if (T.ibre === "cubuk") h += '<g id="' + p + 'Ibre" class="kIbresi" style="transform-origin:160px 160px;transform:rotate(-135deg)">' +
    '<polygon points="157.5,160 162.5,160 160.8,30 159.2,30" fill="' + T.ibreRenk + '" filter="url(#' + f + 'Yumus)"/></g>';
  else h += '<g id="' + p + 'Ibre" class="kIbresi" style="display:none"></g>';
  // iç disk ve yazılar
  const dijital = stil === "dijital";
  h += '<circle cx="160" cy="160" r="88" fill="url(#' + f + 'Gb)" stroke="' + T.diskKenar + '" stroke-width="1.6"/>' +
    '<circle cx="160" cy="160" r="81" fill="none" stroke="' + T.diskKenar + '" stroke-opacity=".3" stroke-width="1"/>' +
    '<text id="' + o.hiz + '" class="kHizi" x="160" y="' + (dijital ? 178 : 172) + '" text-anchor="middle" font-size="' + (dijital ? 76 : 68) + '" font-weight="800" fill="' + T.yazi + '"' +
    (dijital ? ' font-family="ui-monospace,Menlo,Consolas,monospace"' : "") + ' filter="url(#' + f + 'Yumus)" style="letter-spacing:-1px">0</text>' +
    '<text x="160" y="' + (dijital ? 200 : 195) + '" text-anchor="middle" font-size="13" font-weight="700" fill="' + T.birim + '" letter-spacing="1">km/s</text>' +
    '<text id="' + p + 'Alt" x="160" y="226" text-anchor="middle" font-size="15" font-weight="700" fill="' + T.yazi + '" opacity=".88"></text>' +
    '<text id="' + p + 'Mod" x="160" y="290" text-anchor="middle" font-size="15" font-weight="800" fill="' + T.mod + '" letter-spacing="2" filter="url(#' + f + 'Yumus)"></text>' +
    '<text id="' + p + 'StilAd" x="160" y="62" text-anchor="middle" font-size="13" font-weight="800" fill="' + T.mod + '" letter-spacing="2" opacity="0" style="transition:opacity .4s">' + KADRAN_STILLER.find((s) => s[0] === stil)[1].toUpperCase() + "</text>";
  svg.innerHTML = h;
  svg.dataset.stil = stil;
  if (!svg._dokun) {
    svg._dokun = true;
    svg.style.cursor = "pointer";
    svg.addEventListener("click", (e) => { e.stopPropagation(); kadranSonraki(svg); });
  }
}
/* Kadrana dokununca sıradaki görünüm; ibre, bant ve yazılar korunur */
function kadranSonraki(svg) {
  const o = svg._kadran, eski = kadranStil();
  const i = KADRAN_STILLER.findIndex((s) => s[0] === eski);
  try { localStorage.setItem("kadranStil", KADRAN_STILLER[(i + 1) % KADRAN_STILLER.length][0]); } catch (e) {}
  const q = (id) => svg.querySelector("#" + id);
  const sakla = { hiz: q(o.hiz) && q(o.hiz).textContent, cls: q(o.hiz) && q(o.hiz).getAttribute("class"),
    yay: q(o.p + "Yay") && q(o.p + "Yay").getAttribute("stroke-dasharray"), ibre: q(o.p + "Ibre") && q(o.p + "Ibre").style.transform,
    alt: q(o.p + "Alt") && q(o.p + "Alt").textContent, mod: q(o.p + "Mod") && q(o.p + "Mod").textContent,
    sv: q(o.p + "Sinir") && q(o.p + "Sinir").getAttribute("visibility"), st: q(o.p + "Sinir") && q(o.p + "Sinir").getAttribute("transform") };
  kadranKur(svg, o);
  if (sakla.hiz != null) { q(o.hiz).textContent = sakla.hiz; q(o.hiz).setAttribute("class", sakla.cls || "kHizi"); }
  if (sakla.yay) q(o.p + "Yay").setAttribute("stroke-dasharray", sakla.yay);
  if (sakla.ibre && q(o.p + "Ibre").style.display !== "none") q(o.p + "Ibre").style.transform = sakla.ibre;
  q(o.p + "Alt").textContent = sakla.alt || ""; q(o.p + "Mod").textContent = sakla.mod || "";
  if (sakla.sv) q(o.p + "Sinir").setAttribute("visibility", sakla.sv);
  if (sakla.st) q(o.p + "Sinir").setAttribute("transform", sakla.st);
  const ad = q(o.p + "StilAd");
  ad.style.opacity = "1"; setTimeout(() => { ad.style.opacity = "0"; }, 1300);
}
/* Hıza göre bant rengi: sınır aşılınca kırmızıya döner. */
function kadranRenk(svg, p, asim) {
  const yay = svg.querySelector("#" + p + "Yay");
  if (yay) yay.setAttribute("stroke", asim ? (KADRAN_TEMA[kadranStil()].kirmizi) : "url(#" + p + "FYay)");
}
/* Ayarlar'dan değişince açık sayfadaki kadran da yenilensin */
addEventListener("storage", (e) => {
  if (e.key !== "kadranStil") return;
  document.querySelectorAll("svg").forEach((s) => { if (s._kadran && s.dataset.stil !== kadranStil()) { const v = s.dataset.stil; kadranKur(s, s._kadran); } });
});
