const COL = {LOW:"#107c10",positive:"#107c10",RESOLUE:"#107c10",MEDIUM:"#f7630c",EN_COURS:"#f7630c",neutral:"#8a8886",HIGH:"#d13438",negative:"#d13438",REJETEE:"#d13438",NOUVELLE:"#0f6cbd"};
const PAL = ["#0f6cbd","#8764b8","#038387","#c239b3","#986f0b"];
export const esc = v => String(v ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
export const nav = () => document.querySelectorAll(".side a").forEach(a => a.onclick = () => {
  document.querySelectorAll(".side a,.pane").forEach(e => e.classList.remove("on"));
  a.classList.add("on"); document.getElementById(a.dataset.p).classList.add("on");
});
export const msg = t => { document.querySelector("#msg").textContent = t; };
export function donut(el, data) {
  const e = Object.entries(data || {}), n = e.reduce((s, [, v]) => s + v, 0), r = 40, L = 2 * Math.PI * r; let o = 0;
  const arcs = e.map(([k, v], i) => { const l = v / (n || 1) * L, s = `<circle r="${r}" cx="60" cy="60" fill="none" stroke="${COL[k] || PAL[i % 5]}" stroke-width="18" stroke-dasharray="${l} ${L - l}" stroke-dashoffset="${-o}" transform="rotate(-90 60 60)"/>`; o += l; return s; }).join("");
  el.innerHTML = `<div class="chart"><svg viewBox="0 0 120 120" width="130"><circle r="${r}" cx="60" cy="60" fill="none" stroke="#eee" stroke-width="18"/>${arcs}<text x="60" y="66" text-anchor="middle" font-size="20" font-weight="600">${n}</text></svg><ul class="legend">${e.map(([k, v], i) => `<li><i style="background:${COL[k] || PAL[i % 5]}"></i>${esc(k)} <b>${v}</b></li>`).join("")}</ul></div>`;
}
export function line(el, pts) {
  if (!pts.length) { el.innerHTML = '<p class="muted">Pas encore de données.</p>'; return; }
  const W = 360, H = 130, m = Math.max(...pts.map(p => p.y), 1), x = i => 20 + i * (W - 40) / Math.max(pts.length - 1, 1), y = v => H - 25 - v / m * (H - 45);
  const d = pts.map((p, i) => `${x(i)},${y(p.y)}`).join(" ");
  el.innerHTML = `<svg viewBox="0 0 ${W} ${H}" width="100%"><polygon points="${x(0)},${H - 25} ${d} ${x(pts.length - 1)},${H - 25}" fill="#0f6cbd22"/><polyline points="${d}" fill="none" stroke="#0f6cbd" stroke-width="2.5"/>${pts.map((p, i) => `<circle cx="${x(i)}" cy="${y(p.y)}" r="3.5" fill="#0f6cbd"><title>${esc(p.x)} : ${p.y}</title></circle>`).join("")}<text x="20" y="${H - 6}" font-size="10" fill="#616161">${esc(pts[0].x)}</text><text x="${W - 20}" y="${H - 6}" font-size="10" text-anchor="end" fill="#616161">${esc(pts[pts.length - 1].x)}</text></svg>`;
}
export function bars(el, items) {
  el.innerHTML = items.length ? items.map(i => `<div style="margin:6px 0"><small>${esc(i.label)} · <b>${i.value}</b></small><div style="background:#eee;border-radius:4px"><div style="width:${Math.min(i.value, 100)}%;background:${i.value >= 80 ? "#d13438" : i.value >= 50 ? "#f7630c" : "#107c10"};height:10px;border-radius:4px"></div></div></div>`).join("") : '<p class="muted">Pas encore de données.</p>';
}
