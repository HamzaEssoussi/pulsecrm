// Tests d'API PulseCRM. Seuls : node api-tests.mjs  (application Compose démarrée).
// Ils créent des données de test (réclamations, tâche, e-mail, événement).
import { chromium, request } from "playwright";
import { randomUUID } from "node:crypto";
import { pathToFileURL } from "node:url";

const env = process.env;
export const APP = env.DEMO_URL || "http://localhost:3000";
export const PASS = env.DEMO_PASSWORD || "pulsecrm-dev";
export const MAILHOG = env.MAILHOG_URL || "http://localhost:8025";
const URLS = {
  customer: "http://localhost:8080", interaction: "http://localhost:8081",
  notification: "http://localhost:8082", retention: "http://localhost:8083",
  prediction: "http://localhost:8000", sentiment: "http://localhost:8001",
  analytics: "http://localhost:8002",
};
const CHAIN_TIMEOUT = Number(env.CHAIN_TIMEOUT_MS || 90000);
export const results = [];

const sleep = ms => new Promise(r => setTimeout(r, ms));
const check = (cond, msg) => { if (!cond) throw new Error(msg); };

async function test(group, name, fn) {
  try {
    const info = await fn();
    results.push({ group, name, ok: true, info: info || "" });
    console.log(`  OK     ${group} - ${name}`);
  } catch (e) {
    results.push({ group, name, ok: false, info: e.message.split("\n")[0] });
    console.log(`  ECHEC  ${group} - ${name} : ${e.message.split("\n")[0]}`);
  }
}

// Le client Keycloak interdit le "password grant" : on se connecte dans un navigateur
// invisible et on récupère le jeton envoyé à l'API.
export async function getToken(user) {
  const browser = await chromium.launch();
  try {
    const page = await browser.newPage();
    await page.goto(APP);
    await page.getByRole("button", { name: "Se connecter" }).click();
    await page.fill("#username", user);
    await page.fill("#password", PASS);
    const sent = page.waitForRequest(r => r.url().includes("/api/me/") || r.url().includes("/api/admin/"));
    await page.click("#kc-login");
    return (await (await sent).allHeaders()).authorization.replace("Bearer ", "");
  } finally {
    await browser.close();
  }
}

export async function runApiTests() {
  results.length = 0;
  const api = await request.newContext({ timeout: 45000 });
  const call = async (method, url, { token, data, expect = 200 } = {}) => {
    const res = await api.fetch(url, { method, data, headers: token ? { Authorization: `Bearer ${token}` } : {} });
    check(res.status() === expect, `${method} ${new URL(url).pathname} : ${res.status()} au lieu de ${expect}`);
    const text = await res.text();
    try { return JSON.parse(text); } catch { return text; }
  };

  // 1. Santé
  for (const [name, base] of Object.entries({ frontend: APP, ...URLS })) {
    await test("Santé", `${name} : /health et /ready`, async () => {
      await call("GET", `${base}/health`);
      await call("GET", `${base}/ready`);
    });
  }

  let client, client2, admin;
  await test("Sécurité", "Connexion client1, client2 et admin", async () => {
    client = await getToken("client1");
    client2 = await getToken("client2");
    admin = await getToken("admin");
  });

  // 2. Sécurité
  await test("Sécurité", "Sans jeton : 401", () => call("GET", `${APP}/api/me/profile`, { expect: 401 }));
  await test("Sécurité", "Jeton invalide : 401", () => call("GET", `${APP}/api/me/profile`, { token: "abc.def.ghi", expect: 401 }));
  await test("Sécurité", "Client sur une route admin : 403", () => call("GET", `${APP}/api/admin/stats`, { token: client, expect: 403 }));
  await test("Sécurité", "Admin sur une route client : 403", () => call("GET", `${APP}/api/me/profile`, { token: admin, expect: 403 }));
  await test("Sécurité", "Route non exposée par nginx : 404", () => call("GET", `${APP}/api/tasks`, { expect: 404 }));

  // 3. Espace client et administration
  await test("Client", "Le profil ne révèle ni score ni risque", async () => {
    const p = await call("GET", `${APP}/api/me/profile`, { token: client });
    check(!("churnScore" in p) && !("riskLevel" in p), "donnée de risque exposée au client");
  });
  await test("Client", "Profil avec nom vide : 400", () =>
    call("PUT", `${APP}/api/me/profile`, { token: client, data: { name: "" }, expect: 400 }));
  await test("Client", "Réclamation vide : 400", () =>
    call("POST", `${APP}/api/me/complaints`, { token: client, data: { text: " " }, expect: 400 }));
  await test("Client", "Impossible de lire la réclamation d'un autre client", async () => {
    const other = await call("POST", `${APP}/api/me/complaints`, { token: client2, data: { text: "Ma facture contient une erreur" }, expect: 201 });
    await call("GET", `${APP}/api/me/complaints/${other.id}`, { token: client, expect: 404 });
  });
  await test("Admin", "Statut de réclamation invalide : 400", () =>
    call("PUT", `${APP}/api/admin/complaints/1/status`, { token: admin, data: { status: "XYZ" }, expect: 400 }));
  await test("Admin", "Réclamation inconnue : 404", () =>
    call("PUT", `${APP}/api/admin/complaints/999999/status`, { token: admin, data: { status: "EN_COURS" }, expect: 404 }));
  await test("Admin", "Type de notification invalide : 400", () =>
    call("POST", `${APP}/api/admin/notifications`, { token: admin, data: { customerId: 1, type: "SPAM", title: "t", message: "m" }, expect: 400 }));

  // 4. Chaîne Kafka complète : on attend le vrai résultat au lieu d'une pause fixe
  await test("Kafka", "Réclamation -> sentiment -> prédiction -> score", async () => {
    const get = async () => (await call("GET", `${URLS.customer}/api/customers`)).find(c => c.id === 1);
    const before = await get();
    const start = Date.now();
    await call("POST", `${APP}/api/me/complaints`, { token: client, data: { text: "Toujours la même panne, je suis très mécontent et je veux résilier" }, expect: 201 });
    while (Date.now() - start < CHAIN_TIMEOUT) {
      await sleep(2000);
      const now = await get();
      if (now.predictionUpdatedAt !== before.predictionUpdatedAt) {
        return `score ${before.churnScore} -> ${now.churnScore} (${now.predictionSource}) en ${Math.round((Date.now() - start) / 1000)} s`;
      }
    }
    throw new Error(`aucun nouveau score en ${CHAIN_TIMEOUT / 1000} s : vérifier prediction-events et les logs`);
  });

  // 5. Interactions et frise
  await test("Interactions", "Appel, e-mail, offre, réponse et frise", async () => {
    const base = `${URLS.interaction}/api/customers/1`;
    await call("POST", `${base}/calls`, { data: { durationSeconds: 180, summary: "Appel de suivi", outcome: "ACCEPTED" }, expect: 201 });
    await call("POST", `${base}/emails`, { data: { recipient: "client1@pulsecrm.local", subject: "Suivi", body: "Bonjour", outcome: "NO_RESPONSE" }, expect: 201 });
    const offer = await call("POST", `${base}/offers`, { data: { title: "Fidélité", description: "Offre de démonstration" }, expect: 201 });
    await call("POST", `${URLS.interaction}/api/customers/2/offers/${offer.id}/responses`, { data: { response: "ACCEPTED" }, expect: 404 });
    await call("POST", `${base}/offers/${offer.id}/responses`, { data: { response: "REFUSED" }, expect: 201 });
    const types = new Set((await call("GET", `${base}/timeline`)).map(i => i.type));
    for (const t of ["COMPLAINT", "CALL", "EMAIL", "OFFER", "OFFER_RESPONSE"]) check(types.has(t), `${t} absent de la frise`);
  });

  // 6. Rétention et notification
  const fakeId = 9000 + Math.floor(Math.random() * 90000);
  const marker = `DemoTest-${fakeId}`;
  const task = { customerId: fakeId, customerName: marker, score: 92, message: "Test de démonstration", strategy: "SUPPORT_CALL" };
  let taskId;
  await test("Rétention", "Score 50 : tâche refusée (422)", () =>
    call("POST", `${URLS.retention}/api/tasks`, { data: { ...task, score: 50 }, expect: 422 }));
  await test("Rétention", "Une seule tâche active par client", async () => {
    taskId = (await call("POST", `${URLS.retention}/api/tasks`, { data: task, expect: 201 })).id;
    const again = await call("POST", `${URLS.retention}/api/tasks`, { data: task, expect: 201 });
    check(again.id === taskId, "doublon créé");
  });
  await test("Rétention", "Cycle OPEN -> IN_PROGRESS -> DONE et transitions interdites", async () => {
    const url = `${URLS.retention}/api/tasks/${taskId}`;
    await call("PATCH", url, { data: { status: "DONE", scoreAfter: 40 }, expect: 409 });
    await call("PATCH", url, { data: { status: "IN_PROGRESS" } });
    await call("PATCH", url, { data: { status: "DONE" }, expect: 400 });
    const done = await call("PATCH", url, { data: { status: "DONE", scoreAfter: 40 } });
    check(done.status === "DONE", `statut ${done.status}`);
  });
  await test("Notification", "Un seul e-mail d'alerte reçu dans MailHog", async () => {
    const count = async () => (await call("GET", `${MAILHOG}/api/v2/messages?limit=100`)).items
      .filter(m => m.Content.Body.replace(/=\r?\n/g, "").includes(marker)).length;
    for (let i = 0; i < 30 && (await count()) === 0; i++) await sleep(2000);
    const n = await count();
    check(n === 1, `${n} e-mail(s) au lieu de 1`);
  });

  // 7. IA
  const predictBody = { customer_id: 1, complaints_30d: 3, usage_drop_pct: 60, unpaid_invoices: 1, last_comment: "Personne ne résout mon problème" };
  for (const [label, text] of [["negative", "Cela fait trois fois que je contacte le support et personne ne résout mon problème"], ["positive", "Merci, service parfait"]]) {
    await test("Sentiment", `Texte ${label}`, async () => {
      const r = await call("POST", `${URLS.sentiment}/sentiment`, { data: { text } });
      check(r.label === label, `obtenu ${r.label}`);
      return `score ${r.score}`;
    });
  }
  await test("Sentiment", "Texte trop long : 422", () =>
    call("POST", `${URLS.sentiment}/sentiment`, { data: { text: "a".repeat(4001) }, expect: 422 }));
  await test("Prédiction", "Score entre 0 et 100, niveau cohérent", async () => {
    const r = await call("POST", `${URLS.prediction}/predict`, { data: predictBody });
    check(r.score >= 0 && r.score <= 100, `score ${r.score}`);
    const level = r.score >= 80 ? "HIGH" : r.score >= 50 ? "MEDIUM" : "LOW";
    check(r.level === level, `niveau ${r.level} pour ${r.score}`);
    return `${r.score} ${r.level} (${r.source})`;
  });
  await test("Prédiction", "Entrée invalide : 422", () =>
    call("POST", `${URLS.prediction}/predict`, { data: { ...predictBody, usage_drop_pct: 150 }, expect: 422 }));
  await test("Prédiction", "Informations du modèle", () => call("GET", `${URLS.prediction}/model-info`));

  // 8. Statistiques
  for (const path of ["overview", "retention", "agents"]) {
    await test("Analytics", `/stats/${path}`, () => call("GET", `${URLS.analytics}/stats/${path}`));
  }
  await test("Analytics", "Un événement rejoué est ignoré", async () => {
    const data = { eventId: randomUUID(), eventType: "DEMO_TEST", occurredAt: new Date().toISOString() };
    const a = await call("POST", `${URLS.analytics}/api/events`, { data, expect: 202 });
    const b = await call("POST", `${URLS.analytics}/api/events`, { data, expect: 202 });
    check(a.status === "accepted" && b.status === "duplicate", `${a.status} puis ${b.status}`);
  });

  await api.dispose();
  return results;
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  await runApiTests();
  const failed = results.filter(r => !r.ok).length;
  console.log(`\n${results.length - failed}/${results.length} tests réussis`);
  process.exitCode = failed ? 1 : 0;
}
