// Démo PulseCRM sans voix : joue les scénarios et enregistre la vidéo (demo-video/*.webm).
// Prérequis : application lancée (Compose : http://localhost:3000), Kafka UI (8090), MailHog (8025).
// Réglages : KAFKA_HOLD_MS (pause sur chaque topic), CHAIN_TIMEOUT_MS.
import { chromium } from "playwright";
import { APP, PASS, MAILHOG, runApiTests } from "./api-tests.mjs";

const KAFKA_UI = process.env.KAFKA_UI_URL || "http://localhost:8090";
const KAFKA_HOLD = Number(process.env.KAFKA_HOLD_MS || 20000);

const browser = await chromium.launch({ headless: false, slowMo: 250 });
const context = await browser.newContext({ viewport: { width: 1280, height: 720 }, recordVideo: { dir: "demo-video", size: { width: 1280, height: 720 } } });
const page = await context.newPage();
const failures = [];

const say = async (text, ms = 3000) => {
  await page.evaluate(t => {
    let d = document.getElementById("demo-caption");
    if (!d) { d = document.createElement("div"); d.id = "demo-caption"; d.style.cssText = "position:fixed;left:50%;bottom:28px;transform:translateX(-50%);background:#000c;color:#fff;font:600 20px Segoe UI,sans-serif;padding:12px 22px;border-radius:10px;z-index:99999;max-width:80%;text-align:center"; document.body.appendChild(d); }
    d.textContent = t;
  }, text);
  await page.waitForTimeout(ms);
};
const esc = s => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;");
const screen = async (html, ms) => {
  await page.goto("about:blank");
  await page.setContent(`<meta charset="utf-8"><body style="margin:0;min-height:100vh;display:flex;flex-direction:column;justify-content:center;align-items:center;background:#0f6cbd;color:#fff;font-family:Segoe UI,sans-serif">${html}</body>`);
  await page.waitForTimeout(ms);
};
const title = (t, sub = "") => screen(`<h1 style="font-size:48px">${t}</h1><p style="font-size:24px">${sub}</p>`, 3000);

// Un scénario en échec n'arrête pas la vidéo.
const scenario = async (name, sub, fn) => {
  console.log(`\n== ${name}`);
  try { await title(name, sub); await fn(); }
  catch (e) { failures.push(`${name} : ${e.message.split("\n")[0]}`); console.log(failures.at(-1)); }
  await context.clearCookies(); // chaque scénario repart déconnecté
};

const login = async user => {
  await context.clearCookies();
  await page.goto(APP);
  await say(`Page d'accueil : connexion de ${user}`, 2000);
  await page.getByRole("button", { name: "Se connecter" }).click();
  await page.fill("#username", user); await page.fill("#password", PASS);
  await page.click("#kc-login");
  await page.waitForURL(/\/(client|admin)\.html/);
};
const logout = async () => { await page.click("#logout"); await page.waitForURL(/\/$|logged-out/); };
const menu = async name => { await page.click(`.side a[data-p="${name}"]`); await page.waitForTimeout(1200); };
const reload = async () => { await page.reload(); await page.waitForSelector(".side"); await page.waitForTimeout(1500); };

const complaint = async (text, caption) => {
  await menu("home"); await say(caption, 2500);
  await page.fill("#new textarea", text);
  const saved = page.waitForResponse(r => r.url().endsWith("/api/me/complaints") && r.request().method() === "POST");
  await page.click("#new button");
  if (!(await saved).ok()) throw new Error("réclamation refusée");
  await say("Kafka → sentiment → prédiction : le score est recalculé…", 12000);
  await reload();
};

const showScores = async caption => {
  await login("admin");
  await menu("clients"); await say(caption, 5000);
  await page.locator(".d").first().click(); await say("Détail : score, source de la prédiction et raisons", 6000);
  await logout();
};

await title("PulseCRM", "Démonstration : parcours métier, API et Kafka");

await scenario("Scénario 1", "Une réclamation négative", async () => {
  await login("client1");
  await say("Espace client : tableau de bord personnel", 3000);
  await complaint("Cela fait trois fois que je contacte le support et personne ne résout mon problème", "Réclamation négative");
  await menu("complaints"); await say("Mes réclamations : statut NOUVELLE", 2500);
  await page.locator("#list .row").first().click(); await say("Détail de la réclamation", 3000);
  await logout();
  await showScores("Côté administrateur : le score du client a été mis à jour");
});

await scenario("Scénario 2", "Le client insiste : le risque augmente", async () => {
  await login("client1");
  await complaint("Toujours la même panne, c'est inacceptable, je veux résilier mon abonnement", "Deuxième réclamation négative");
  await logout();
  await showScores("Le risque monte ; au-delà de 80, une tâche et une alerte sont créées");
});

await scenario("Scénario 3", "Message positif et texte incompréhensible", async () => {
  await login("client1");
  await complaint("Merci, le service est parfait et le conseiller très aimable", "Réclamation positive");
  await complaint("asdkjh qwpoei zxmnc lkjqwe", "Texte incompréhensible : avec Groq, le score ne doit pas bouger");
  await logout();
});

await scenario("Scénario 4", "Un second client, des données cloisonnées", async () => {
  await login("client2");
  await complaint("Ma dernière facture est fausse, je demande un remboursement", "client2 : problème de facturation");
  await menu("complaints"); await say("client2 ne voit que ses propres réclamations", 4000);
  await menu("profile"); await say("Modification des informations de contact", 2000);
  await page.fill('#prof [name="phone"]', "+216 20 123 456"); await page.click("#prof button");
  await say("Informations enregistrées", 3000);
  await logout();
});

await scenario("Scénario 5", "L'administrateur pilote et traite", async () => {
  await login("admin");
  await say("Indicateurs : clients, réclamations, à traiter, risque élevé", 4000);
  await say("Cercles : risque, sentiments, statuts. Courbe et barres : activité et scores", 5000);
  await menu("complaints"); await say("Réception des réclamations", 3000);
  for (const [i, status] of ["EN_COURS", "RESOLUE", "REJETEE"].entries()) {
    await page.locator("#crows select").nth(i).selectOption(status);
    await page.locator("#crows .sv").nth(i).click();
    await say(`Réclamation passée à ${status}`, 3000);
  }
  await menu("notifs"); await say("Envoi d'une recommandation à un client", 2500);
  await page.selectOption('#send [name="customerId"]', "1");
  await page.selectOption('#send [name="type"]', "RECOMMANDATION");
  await page.fill('#send [name="title"]', "Offre fidélité");
  await page.fill('#send [name="message"]', "Nous vous offrons 20 % pendant 3 mois.");
  await page.click("#send button"); await page.waitForTimeout(2000);
  await reload(); await menu("notifs"); await say("Recommandation dans l'historique", 3000);
  await menu("model"); await say("Modèles utilisés et seuil d'alerte", 4000);
  await logout();
});

await scenario("Scénario 6", "Le client voit le résultat", async () => {
  await login("client1");
  await menu("complaints"); await say("Nouveaux statuts des réclamations", 4000);
  await menu("notifs"); await say("La recommandation de l'administrateur", 4000);
  await logout();
});

await scenario("Tests des API", "Santé, sécurité, règles métier, IA (quelques minutes)", async () => {
  await screen("<h2>Tests en cours…</h2>", 500);
  const results = await runApiTests();
  const ok = results.filter(r => r.ok).length;
  results.filter(r => !r.ok).forEach(r => failures.push(`${r.group} - ${r.name} : ${r.info}`));
  for (let i = 0; i < results.length; i += 12) {
    const rows = results.slice(i, i + 12).map(r => `<tr style="background:${r.ok ? "#fff" : "#fde7e9"}"><td>${r.group}</td><td>${esc(r.name)}</td><td><b style="color:${r.ok ? "#107c10" : "#d13438"}">${r.ok ? "OK" : "ÉCHEC"}</b></td><td>${esc(r.info)}</td></tr>`).join("");
    await screen(`<h2>Tests des API : ${ok}/${results.length} réussis</h2><table cellpadding="6" style="color:#222;border-collapse:collapse;font-size:15px;max-width:1220px">${rows}</table>`, 8000);
  }
});

await scenario("MailHog", "Les alertes reçues par e-mail", async () => {
  await page.goto(MAILHOG);
  await say("Alertes envoyées à l'agent et au responsable", 7000);
});

await scenario("Kafka", "Les événements circulent entre les services", async () => {
  const base = `${KAFKA_UI}/ui/clusters/pulsecrm`;
  await page.goto(`${base}/all-topics`); await say("Les quatre topics métier", 8000);
  for (const [topic, caption] of [
    ["interaction-events", "Réclamations, appels, e-mails et offres"],
    ["customer-events", "Demandes de prédiction"],
    ["prediction-events", "Sentiments analysés et scores recalculés"],
    ["retention-events", "Tâches de fidélisation et alertes"],
  ]) {
    await page.goto(`${base}/all-topics/${topic}/messages`);
    await say(`${topic} : chargement des messages…`, 1000);
    // Kafka UI est lent : on attend que les messages soient réellement affichés.
    await page.getByText(/eventId/).first().waitFor({ timeout: 90000 })
      .catch(() => failures.push(`${topic} : aucun message affiché après 90 s`));
    await say(`${topic} : ${caption}`, KAFKA_HOLD);
  }
  await page.goto(`${base}/consumer-groups`); await say("Les groupes de consommateurs et leur retard", 12000);
});

await title("Fin de la démonstration", failures.length ? `${failures.length} point(s) à vérifier (voir le terminal)` : "Tous les scénarios ont réussi");
await context.close(); await browser.close();
console.log("\nVidéo enregistrée dans demo-video/");
if (failures.length) { console.log("A vérifier :\n- " + failures.join("\n- ")); process.exitCode = 1; }
