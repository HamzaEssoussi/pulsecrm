import Keycloak from "/keycloak.js";

(() => {
  const keycloak = new Keycloak({ url: "http://localhost:8180", realm: "pulsecrm", clientId: "pulsecrm-dashboard" });
  const landing = document.body.dataset.role === "landing";
  const targetForRole = () => {
    const roles = keycloak.tokenParsed?.realm_access?.roles || [];
    if (roles.includes("ADMIN")) return "/admin.html";
    if (roles.includes("CLIENT")) return "/client.html";
    throw new Error("Aucun rôle PulseCRM n'est attribué à ce compte.");
  };
  const options = landing
    ? { pkceMethod: "S256", checkLoginIframe: false }
    : { onLoad: "login-required", pkceMethod: "S256", checkLoginIframe: false };

  // Compte tout juste créé : crée la fiche client, donne le rôle CLIENT, puis renouvelle le token.
  const ensureOnboarded = async () => {
    const roles = keycloak.tokenParsed?.realm_access?.roles || [];
    if (roles.includes("ADMIN") || (roles.includes("CLIENT") && keycloak.tokenParsed.customer_id)) return;
    const response = await fetch("/api/onboard", { method: "POST", headers: { Authorization: `Bearer ${keycloak.token}` } });
    if (!response.ok) throw new Error(`Création de votre espace client impossible (erreur ${response.status}).`);
    await keycloak.updateToken(-1);
  };

  const ready = keycloak.init(options).then(async authenticated => {
    if (landing && !authenticated) { document.body.hidden = false; return false; }
    await ensureOnboarded();
    const target = targetForRole();
    if (document.body.dataset.role !== target.slice(1, -5)) { window.location.replace(target); return false; }
    document.body.hidden = false;
    window.setInterval(() => keycloak.updateToken(60).catch(() => keycloak.logout()), 10000);
    return true;
  }).catch(error => {
    document.body.hidden = false;
    const message = document.querySelector("#auth-error");
    if (message) message.textContent = error.message || "Connexion à Keycloak impossible.";
    else document.body.textContent = error.message || "Connexion à Keycloak impossible.";
    throw error;
  });

  window.pulseAuth = {
    ready,
    login: () => keycloak.login({ redirectUri: `${window.location.origin}/` }),
    register: () => keycloak.register({ redirectUri: `${window.location.origin}/` }),
    logout: () => keycloak.logout({ redirectUri: `${window.location.origin}/` }),
    async api(path, options = {}) {
      await ready;
      if (!keycloak.authenticated) throw new Error("Session expirée.");
      await keycloak.updateToken(30);
      const headers = new Headers(options.headers || {});
      headers.set("Authorization", `Bearer ${keycloak.token}`);
      if (options.body) headers.set("Content-Type", "application/json");
      const response = await fetch(path, { ...options, headers });
      if (!response.ok) throw new Error(`Erreur API ${response.status}`);
      if (response.status === 204) return null;
      return response.json();
    }
  };
})();
