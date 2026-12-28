// Démo PulseCRM sans voix : joue les scénarios et enregistre la vidéo (demo-video/*.webm).
// Prérequis : application lancée (Compose : http://localhost:3000) + Kafka UI sur http://localhost:8090.
import { chromium } from "playwright";

const APP = process.env.DEMO_URL || "http://localhost:3000";
const KAFKA_UI = process.env.KAFKA_UI_URL || "http://localhost:8090";
const PASS = process.env.DEMO_PASSWORD || "pulsecrm-dev";

const browser = await chromium.launch({ headless: false, slowMo: 250 });
const context = await browser.newContext({ viewport: { width: 1280, height: 720 }, recordVideo: { dir: "demo-video", size: { width: 1280, height: 720 } } });
const page = await context.newPage();

// Sous-titre affiché en bas de l'écran (la vidéo n'a pas de voix).
const say = async (text, ms = 3000) => {
  await page.evaluate(t => {
    let d = document.getElementById("demo-caption");
    if (!d) { d = document.createElement("div"); d.id = "demo-caption"; d.style.cssText = "position:fixed;left:50%;bottom:28px;transform:translateX(-50%);background:#000c;color:#fff;font:600 20px Segoe UI,sans-serif;padding:12px 22px;border-radius:10px;z-index:99999;max-width:80%;text-align:center"; document.body.appendChild(d); }
    d.textContent = t;
  }, text);
  await page.waitForTimeout(ms);
};
const title = async (t, sub) => { await page.goto("about:blank"); await page.setContent(`<body style="margin:0;height:100vh;display:flex;flex-direction:column;justify-content:center;align-items:center;background:#0f6cbd;color:#fff;font-family:Segoe UI,sans-serif"><h1 style="font-size:48px">${t}</h1><p style="font-size:24px">${sub || ""}</p></body>`); await page.waitForTimeout(3000); };

const login = async user => {
  await page.goto(APP);
  await say(`Page d'accueil : connexion de ${user}`, 2000);
  await page.getByRole("button", { name: "Se connecter" }).click();
  await page.fill("#username", user); await page.fill("#password", PASS);
  await page.click("#kc-login");
  await page.waitForURL(/\/(client|admin)\.html/);
};
const logout = async () => { await page.click("#logout"); await page.waitForURL(/\/$|logged-out/); };
const menu = async name => { await page.click(`.side a[data-p="${name}"]`); await page.waitForTimeout(1200); };
const complaint = async (text, caption) => {
  await menu("home"); await say(caption, 2000);
  await page.fill("#new textarea", text); await page.click("#new button");
  await say("Kafka → sentiment → prédiction : le score est recalculé…", 9000);
};

await title("PulseCRM", "Démonstration : client, administrateur, Kafka, Kubernetes");

// Scénario 1 : le client
await login("client1");
await say("Espace client : tableau de bord personnel", 3000);
await complaint("Cela fait trois fois que je contacte le support et personne ne résout mon problème", "Scénario 1 : réclamation négative");
await menu("complaints"); await say("Mes réclamations : statut NOUVELLE", 2500);
await page.locator(".row").first().click(); await say("Détail de la réclamation", 2500);
await page.goBack().catch(() => {}); await page.waitForTimeout(500);
await complaint("Merci, le service est parfait et le conseiller très aimable", "Scénario 2 : réclamation positive");
await complaint("asdkjh qwpoei zxmnc lkjqwe", "Scénario 3 : texte incompréhensible (le score ne doit pas bouger)");
await menu("profile"); await say("Le client modifie ses informations de contact", 2500);
await page.fill('#prof [name="phone"]', "+216 20 123 456"); await page.click("#prof button"); await say("Informations enregistrées", 2000);
await menu("notifs"); await say("Notifications reçues", 2000);
await logout();

// Scénario 4 : l'administrateur
await login("admin");
await say("Espace administrateur : statistiques en temps réel", 3500);
await say("Cercles : risque, sentiments, statuts. Courbe : réclamations par jour. Barres : scores de churn", 4500);
await menu("clients"); await say("Tous les clients avec score, risque et sentiment", 3000);
await page.locator(".d").first().click(); await say("Détails d'un client", 2500);
await menu("complaints"); await say("Réception des réclamations des clients", 2500);
await page.locator("#crows select").first().selectOption("EN_COURS"); await page.locator(".sv").first().click(); await say("L'administrateur passe la réclamation à EN_COURS", 3000);
await menu("notifs"); await say("Envoi manuel d'une recommandation à un client choisi", 2500);
await page.selectOption('#send [name="type"]', "RECOMMANDATION");
await page.fill('#send [name="title"]', "Offre fidélité"); await page.fill('#send [name="message"]', "Nous vous offrons 20 % pendant 3 mois.");
await page.click("#send button"); await say("Notification envoyée", 2500);
await menu("model"); await say("Modèles utilisés : sentiment, prédiction, seuil d'alerte", 3000);
await logout();

// Le client voit le changement
await login("client1");
await menu("complaints"); await say("Le client voit le nouveau statut", 3000);
await menu("notifs"); await say("Et la recommandation envoyée par l'administrateur", 3500);
await logout();

// Kafka
await title("Kafka", "Les événements circulent entre les services");
await page.goto(`${KAFKA_UI}/ui/clusters/pulsecrm/all-topics`); await say("Kafka UI : les topics du système", 4000);
await page.goto(`${KAFKA_UI}/ui/clusters/pulsecrm/all-topics/interaction-events/messages`); await say("Événements de réclamation reçus (interaction-events)", 5000);
await page.goto(`${KAFKA_UI}/ui/clusters/pulsecrm/all-topics/prediction-events/messages`); await say("Scores recalculés (prediction-events)", 5000);

await title("Kubernetes", "Voir la partie terminale enregistrée à côté");
await title("Fin de la démonstration", "PulseCRM");
await context.close(); await browser.close();
console.log("Vidéo enregistrée dans le dossier demo-video/");
