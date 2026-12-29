/* Araç Medya – hız kadranı (0–180 km/s, 270°). Gösterge ve oynatıcı aynı kadranı kullanır.
 * kadranKur(svg, {p:"k", hiz:"hiz"}) svg'nin içini çizer. Kimlikler: p+"Cizgi", p+"Yay" (r=128, 270° = 603,2),
 * p+"Ibre", p+"Sinir", p+"Alt" (yolculuk km), p+"Mod" (alt yazı), hız yazısı: hiz. */
function kadranKur(svg, o) {
  const p = o.p, R = (a) => a * Math.PI / 180, x = (r, a) => (160 + r * Math.cos(R(a))).toFixed(1), y = (r, a) => (160 + r * Math.sin(R(a))).toFixed(1);
  const aci = (v) => 135 + v / 180 * 270;
  let cz = "";
  for (let v = 0; v <= 180; v += 5) {
    const a = aci(v), buyuk = v % 10 === 0, kirmizi = v >= 140;
    const r1 = buyuk ? 134 : 138, r2 = 145;
    cz += '<line x1="' + x(r1, a) + '" y1="' + y(r1, a) + '" x2="' + x(r2, a) + '" y2="' + y(r2, a) + '" stroke="' +
      (kirmizi ? (buyuk ? "#FF4D5E" : "rgba(255,77,94,.55)") : (buyuk ? "rgba(225,240,255,.85)" : "rgba(150,195,255,.35)")) +
      '" stroke-width="' + (buyuk ? 2.2 : 1.2) + '" stroke-linecap="round"/>';
    if (buyuk) cz += '<text x="' + x(111, a) + '" y="' + (+y(111, a) + 4).toFixed(1) + '" text-anchor="middle" font-size="' + (v >= 100 ? 10.5 : 11.5) +
      '" font-weight="700" fill="' + (kirmizi ? "#FF7A86" : "rgba(205,225,250,.78)") + '">' + v + "</text>";
  }
  const f = p + "F";
  svg.innerHTML =
    '<defs>' +
    '<radialGradient id="' + f + 'Ic" cx="50%" cy="45%" r="60%"><stop offset="0" stop-color="#0F1C33"/><stop offset=".7" stop-color="#070C17"/><stop offset="1" stop-color="#03050A"/></radialGradient>' +
    '<radialGradient id="' + f + 'Gb" cx="50%" cy="40%" r="60%"><stop offset="0" stop-color="#0D1A2E"/><stop offset="1" stop-color="#04070E"/></radialGradient>' +
    '<linearGradient id="' + f + 'Yay" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="#2E8BFF"/><stop offset=".55" stop-color="#36D6FF"/><stop offset="1" stop-color="#8FF3FF"/></linearGradient>' +
    '<linearGradient id="' + f + 'Ibre" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="#36D6FF" stop-opacity="0"/><stop offset="1" stop-color="#E9FBFF"/></linearGradient>' +
    '<filter id="' + f + 'Isik" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="3.2" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>' +
    '<filter id="' + f + 'Yumus" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="2" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>' +
    '</defs>' +
    // zemin ve dış ışık halkası (0–140 mavi, 140–180 kırmızı)
    '<circle cx="160" cy="160" r="156" fill="url(#' + f + 'Ic)" stroke="rgba(70,150,255,.28)" stroke-width="1.5"/>' +
    '<circle cx="160" cy="160" r="151" fill="none" stroke="#2E9BFF" stroke-opacity=".55" stroke-width="2.5" stroke-dasharray="553.5 948.8" transform="rotate(135 160 160)" filter="url(#' + f + 'Yumus)"/>' +
    '<circle cx="160" cy="160" r="151" fill="none" stroke="#FF3B4E" stroke-width="3" stroke-dasharray="0 553.5 158.1 948.8" transform="rotate(135 160 160)" filter="url(#' + f + 'Isik)"/>' +
    '<g id="' + p + 'Cizgi">' + cz + '</g>' +
    // dolan bant
    '<circle cx="160" cy="160" r="128" fill="none" stroke="rgba(120,170,255,.08)" stroke-width="7" stroke-dasharray="603.2 804.2" transform="rotate(135 160 160)"/>' +
    '<circle id="' + p + 'Yay" class="kYayi" cx="160" cy="160" r="128" fill="none" stroke="url(#' + f + 'Yay)" stroke-width="7" stroke-linecap="round" stroke-dasharray="0 804.2" transform="rotate(135 160 160)" filter="url(#' + f + 'Isik)"/>' +
    '<line id="' + p + 'Sinir" x1="160" y1="12" x2="160" y2="30" stroke="#FF3B4E" stroke-width="4" stroke-linecap="round" visibility="hidden" filter="url(#' + f + 'Yumus)"/>' +
    // ibre: ortadan değil, kenarda parlayan ışık çubuğu
    '<g id="' + p + 'Ibre" class="kIbresi" style="transform-origin:160px 160px;transform:rotate(-135deg)">' +
    '<polygon points="157,72 163,72 161.2,16 158.8,16" fill="url(#' + f + 'Ibre)" filter="url(#' + f + 'Isik)"/>' +
    '<circle cx="160" cy="32" r="3.2" fill="#F2FDFF" filter="url(#' + f + 'Isik)"/></g>' +
    // iç disk
    '<circle cx="160" cy="160" r="88" fill="url(#' + f + 'Gb)" stroke="rgba(90,175,255,.55)" stroke-width="1.6"/>' +
    '<circle cx="160" cy="160" r="81" fill="none" stroke="rgba(90,175,255,.14)" stroke-width="1"/>' +
    '<text id="' + o.hiz + '" class="kHizi" x="160" y="172" text-anchor="middle" font-size="68" font-weight="800" fill="#F4F9FF" filter="url(#' + f + 'Yumus)" style="letter-spacing:-1px">0</text>' +
    '<text x="160" y="195" text-anchor="middle" font-size="13" font-weight="700" fill="#8DB6E6" letter-spacing="1">km/s</text>' +
    '<text id="' + p + 'Alt" x="160" y="226" text-anchor="middle" font-size="15" font-weight="700" fill="#DCE8F8"></text>' +
    '<text id="' + p + 'Mod" x="160" y="290" text-anchor="middle" font-size="15" font-weight="800" fill="#36C8FF" letter-spacing="2" filter="url(#' + f + 'Yumus)"></text>';
}
/* Hıza göre bant rengi: sınır aşılınca kırmızıya döner. */
function kadranRenk(svg, p, asim) {
  const yay = svg.querySelector("#" + p + "Yay");
  if (yay) yay.setAttribute("stroke", asim ? "#FF3B4E" : "url(#" + p + "FYay)");
}
