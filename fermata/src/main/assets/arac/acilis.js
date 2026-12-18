/* Araç Medya: açılış animasyonu. Uygulama her açıldığında bir kez (sayfa geçişlerinde değil). */
(function () {
  try { if (sessionStorage.getItem("acilisGosterildi")) return; sessionStorage.setItem("acilisGosterildi", "1"); } catch (e) { return; }
  if (depoOku("acilis", "acik") === "kapali") return;
  const kok = typeof depoOku === "function" && depoOku("gorunum", "neon") === "kokpit";
  const c1 = kok ? "#FFB020" : "#00F0D0", c2 = kok ? "#FF6A00" : "#FF2E9A";
  const d = document.createElement("div"); d.id = "acilis";
  const H = "M31,37V71M46,37V71M31,54H46", K2 = "M62,37V71M78,37L64.5,54L78.5,71";
  const katman = (p, r, s, a, cls) => '<path class="' + cls + '" d="' + p + '" stroke="' + r + '" stroke-width="' + s + '" stroke-opacity="' + a + '" fill="none" stroke-linecap="round" stroke-linejoin="round" pathLength="100"/>';
  d.innerHTML = '<div class="ac-isik"></div><svg viewBox="14 14 80 80" aria-hidden="true">' +
    '<circle cx="54" cy="54" r="38" fill="#0E0B1F" class="ac-daire"/>' +
    katman(H, c1, 14, .16, "ac-h") + katman(H, c1, 9, .35, "ac-h") + katman(H, "#E6FFFB", 4.5, 1, "ac-h") +
    katman(K2, c2, 14, .16, "ac-k") + katman(K2, c2, 9, .35, "ac-k") + katman(K2, "#FFE3F1", 4.5, 1, "ac-k") +
    '</svg><div class="ac-yazi">ARAÇ MEDYA</div>';
  const st = document.createElement("style");
  st.textContent = '#acilis{position:fixed;inset:0;z-index:9999;background:#05060D;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:10px;transition:opacity .5s ease,transform .6s ease}' +
    '#acilis.bitti{opacity:0;transform:scale(1.08);pointer-events:none}' +
    '#acilis svg{width:min(42vh,240px);height:min(42vh,240px);position:relative}' +
    '#acilis .ac-isik{position:absolute;width:70vh;height:70vh;border-radius:50%;background:radial-gradient(circle,' + c1 + '33 0%,' + c2 + '1f 35%,transparent 65%);filter:blur(10px);opacity:0;animation:acIsik 1.6s .5s ease forwards}' +
    '#acilis .ac-daire{transform-origin:54px 54px;transform:scale(.6);opacity:0;animation:acDaire .6s ease-out forwards}' +
    '#acilis path{stroke-dasharray:100;stroke-dashoffset:100}' +
    '#acilis .ac-h{animation:acCiz .7s .25s ease-out forwards,acTitre .5s 1.05s steps(2) 1}' +
    '#acilis .ac-k{animation:acCiz .7s .55s ease-out forwards,acTitre .5s 1.3s steps(2) 1}' +
    '#acilis .ac-yazi{color:#EEF2FA;font-weight:800;letter-spacing:.45em;font-size:clamp(14px,3.2vh,20px);opacity:0;transform:translateY(8px);animation:acYazi .6s 1.1s ease forwards;padding-left:.45em}' +
    '@keyframes acCiz{to{stroke-dashoffset:0}}@keyframes acDaire{to{transform:scale(1);opacity:1}}' +
    '@keyframes acTitre{0%{opacity:1}50%{opacity:.35}100%{opacity:1}}@keyframes acIsik{to{opacity:1}}@keyframes acYazi{to{opacity:.85;transform:none}}';
  document.head.appendChild(st);
  const ekle = () => { document.body.appendChild(d); setTimeout(() => d.classList.add("bitti"), 2300); setTimeout(() => d.remove(), 2900); };
  d.addEventListener("click", () => { d.classList.add("bitti"); setTimeout(() => d.remove(), 600); });
  if (document.body) ekle(); else document.addEventListener("DOMContentLoaded", ekle);
})();
