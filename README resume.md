# PulseCRM — Le CRM qui détecte les clients avant qu'ils partent

CRM prédictif **Cloud Native** basé sur des microservices. Il surveille le comportement des clients, calcule un **risque de départ (churn) de 0 à 100**, détecte le mécontentement dans leurs réclamations et **déclenche automatiquement des actions de fidélisation**.

> **Problématique :** comment une entreprise peut-elle anticiper le départ de ses clients et agir automatiquement pour les fidéliser grâce à une architecture CRM Cloud Native basée sur les microservices ?

**Sommaire**

1. [Le problème métier](#1-le-problème-métier)
2. [Fonctionnalités](#2-fonctionnalités)
3. [Architecture cible](#3-architecture-cible)
4. [Les 7 microservices](#4-les-7-microservices)
5. [Rôle de chaque technologie](#5-rôle-de-chaque-technologie)
6. [Événements et messages](#6-événements-et-messages)
7. [Scénario de démonstration](#7-scénario-de-démonstration)
8. [État d'avancement](#8-état-davancement)
9. [Feuille de route détaillée (20 étapes)](#9-feuille-de-route-détaillée-20-étapes)
10. [Installation et démarrage de la V1](#10-installation-et-démarrage-de-la-v1)
11. [Score de churn (V1)](#11-score-de-churn-v1)
12. [Commandes, tests et dépannage](#12-commandes-tests-et-dépannage)
13. [Structure du projet](#13-structure-du-projet)

---

## 1. Le problème métier

Prenons une entreprise de télécommunications avec 20 000 clients. Certains clients, progressivement :

- réduisent leur utilisation des services ;
- contactent plusieurs fois le support pour se plaindre ;
- ne renouvellent plus leurs abonnements ;
- ignorent les offres commerciales ;
- rencontrent des problèmes de facturation.

L'entreprise découvre souvent leur insatisfaction **quand ils ont déjà décidé de partir**. PulseCRM inverse cette logique : il détecte les signes d'insatisfaction **avant** le départ, et aide les équipes commerciales à agir au bon moment.

## 2. Fonctionnalités

| Fonctionnalité | Description |
|---|---|
| **Score de risque de départ (Churn Score)** | Chaque client reçoit un score de 0 à 100 calculé à partir de ses signaux (réclamations, baisse d'usage, factures impayées, offres ignorées, sentiment). |
| **Détecteur de mécontentement** | Analyse du texte des réclamations et commentaires. Un sentiment négatif augmente le score et la priorité du client. |
| **Système de sauvetage automatique** | Quand le risque dépasse 80/100 : une tâche urgente est créée, le responsable est notifié, le commercial contacte le client, et l'évolution de la satisfaction est suivie. |
| **Mémoire de la relation client** | Historique complet : appels, réclamations, emails, offres proposées, réponses du client, actions de fidélisation. Le commercial comprend pourquoi le client est mécontent et ce qui a déjà été tenté. |

Exemple de scores :

| Client | Signaux détectés | Risque |
|---|---|---|
| Client A | 3 réclamations récentes | 90/100 |
| Client B | Baisse d'utilisation | 72/100 |
| Client C | Client actif et satisfait | 12/100 |

## 3. Architecture cible

Quatre couches :

1. **Présentation** : dashboard CRM.
2. **Métier** : 7 microservices (Spring Boot et Python).
3. **Communication** : REST entre le dashboard et les API, Kafka pour les événements interservices.
4. **Infrastructure** : Docker, Kubernetes, Istio, PostgreSQL, Redis, Prometheus et Grafana, Keycloak.

```
                          ┌──────────────────────────┐
                          │  Dashboard CRM (Web)     │
                          └────────────┬─────────────┘
                                       │ HTTPS + JWT (Keycloak)
   ┌───────────────────────────────────┼────────────────────────────────────┐
   │ Kubernetes + Istio (mTLS, sidecars Envoy)                              │
   │                                   │                                    │
   │  Customer ── Interaction ── Retention ── Notification   (Spring Boot)  │
   │     │            │             │             │                         │
   │  PostgreSQL   PostgreSQL    PostgreSQL    PostgreSQL     1 base/service│
   │                                                                        │
   │  Prediction ── Sentiment ── Analytics                      (Python)    │
   │                                                                        │
   │  Kafka KRaft ──► événements métier                                     │
   │  Redis (cache des scores et profils)                                   │
   └───────────────────────────────────┬────────────────────────────────────┘
                                       │ métriques
                             Prometheus ──► Grafana
```

Règles d'architecture :

- **Une base de données par service** : aucun service ne lit la base d'un autre.
- **REST pour le dashboard**. **Kafka pour les échanges interservices asynchrones** (les services réagissent aux faits métier sans s'appeler directement).
- Chaque service est **conteneurisé** et **déployable indépendamment**.

## 4. Les 7 microservices

| # | Service | Techno | Responsabilité |
|---|---|---|---|
| 1 | **Customer Service** | Spring Boot | Clients, abonnements, profils. |
| 2 | **Interaction Service** | Spring Boot | Appels, réclamations, emails, offres, réponses, commentaires. |
| 3 | **Prediction Service** | Python | Analyse des comportements et calcul du risque de départ (modèle ML). |
| 4 | **Sentiment Service** | Python | Analyse des textes et détection de l'insatisfaction. |
| 5 | **Retention Service** | Spring Boot | Création automatique des stratégies et tâches de fidélisation, suivi de leur statut. |
| 6 | **Notification Service** | Spring Boot | Envoi des alertes aux commerciaux et responsables. |
| 7 | **Analytics Service** | Python | Statistiques : clients à risque, taux de rétention, performance commerciale. |

## 5. Rôle de chaque technologie

| Technologie | Utilisation dans PulseCRM | Sans elle |
|---|---|---|
| **Spring Boot** | Services métier (Customer, Interaction, Retention, Notification). | Autre framework backend nécessaire. |
| **Python** | Orchestration de la prédiction via Groq et analyse des sentiments. | Analyse plus compliquée à développer. |
| **API REST** | Communication frontend/backend et opérations synchrones. | Autre protocole nécessaire. |
| **Docker** | Conteneurisation de chaque service. | Installation manuelle des environnements. |
| **Kubernetes** | Déploiement et orchestration des conteneurs. | Gestion manuelle des conteneurs. |
| **Pods** | Unité de déploiement hébergeant les microservices. | Pas d'unité de déploiement Kubernetes. |
| **Istio** | Sécurité (mTLS) et contrôle du trafic entre services. | Réseau à configurer autrement. |
| **Dapr** | Abstraction de la communication Pub/Sub. | Intégration directe des brokers dans chaque service. |
| **Kafka** | Transport des événements métier (comportements clients). | Appels directs ou autre broker. |
| **RabbitMQ** | File des tâches de fidélisation et des notifications. | Gestion des tâches sans file dédiée. |
| **Redis** | Cache des scores et profils fréquemment consultés. | Sollicitations plus fréquentes des bases. |
| **PostgreSQL** | Stockage indépendant des données de chaque service. | Autre solution de persistance. |
| **Keycloak** | Authentification, rôles et tokens JWT. | Gestion des utilisateurs à développer. |
| **Autoscaling (HPA)** | Adapte le nombre de Pods à la charge. | Dimensionnement manuel. |
| **Prometheus + Grafana** | Collecte des métriques et visualisation. | Supervision moins centralisée. |

**Kafka ou RabbitMQ, lequel pour quoi ?**
- **Kafka** = journal d'événements métier (`ComplaintCreated`...), rejouables et lisibles par plusieurs services à la fois.
- **RabbitMQ** = file de tâches (une tâche de fidélisation ou une notification est traitée **une seule fois** par un consommateur).

## 6. Événements et messages

### Kafka — événements métier

| Topic / événement | Publié par | Consommé par |
|---|---|---|
| `customer-events` / `PREDICTION_REQUESTED` | Customer | Sentiment |
| `interaction-events` / `COMPLAINT_CREATED` | Interaction | Customer |
| `prediction-events` / `SENTIMENT_ANALYZED` | Sentiment | Prediction |
| `prediction-events` / `CHURN_SCORE_UPDATED` | Prediction | Customer, Retention |
| `retention-events` / `TASK_CREATED`, `HIGH_CHURN_RISK_DETECTED`, `TASK_STATUS_UPDATED` | Retention | Notification, Interaction |

Analytics consomme les quatre topics. Chaque événement est une enveloppe JSON `{eventId, type, timestamp, payload}` ; les identifiants déterministes et les clés métier permettent le traitement idempotent.

## 7. Scénario de démonstration

Le client n°125 contacte le support pour la troisième fois en une semaine :

1. **Réclamation** — l'Interaction Service l'enregistre dans PostgreSQL.
2. **Événement** — Interaction publie `COMPLAINT_CREATED`; Customer enrichit les données depuis sa base et demande une prédiction par Kafka.
3. **Mécontentement** — le Sentiment Service (Python) analyse le texte et détecte une forte insatisfaction.
4. **Risque** — le Prediction Service (Python) calcule un risque de **92/100**.
5. **Sauvetage** — le Retention Service crée une tâche urgente idempotente et publie les événements de tâche.
6. **Notification** — Notification consomme l'alerte Kafka et envoie un email via MailHog.
7. **Alerte** — le responsable reçoit : « Client 125 : risque élevé de départ, intervention recommandée ».
8. **Suivi** — le score est actualisé ; Redis sert le score récent au dashboard.

Pendant ce temps : Docker et Kubernetes hébergent les services, Istio contrôle leurs communications, Grafana surveille les performances.

## 8. État d'avancement

| Élément | État |
|---|---|
| Customer Service | Profil, abonnement et score ; il ne possède plus les tâches |
| Interaction Service | Réclamations, appels, emails, offres, réponses et frise |
| Prediction + Sentiment | Score et catégorie via Groq ; sentiment séparé |
| Retention + Notification | Tâches à seuil, transitions, stratégies et emails de développement |
| Analytics | Read model et endpoints de statistiques |
| PostgreSQL | Cinq bases isolées pour les services persistants |
| Docker Compose | Services applicatifs, PostgreSQL, Redis, Kafka KRaft, Kafka UI et MailHog |
| Étapes 1 à 7 | **Implémentées** |
| Étape 8 — Kafka et Kafka UI | **Implémentée** |
| Étape 9 — RabbitMQ | **À faire** |
| Étape 10 — Cache Redis | **Implémentée** |
| Étape 11 — Dapr | **À faire** |
| Étape 12 — Authentification Keycloak | **Implémentée** |
| Étapes 13 à 20 | **À faire** |

**Architecture actuelle (étapes 1 à 8, 10 et 12)**

```
Navigateur ──OIDC/PKCE──► Keycloak (:8180)
Navigateur ──JWT──► frontend/nginx (:3000) ──► APIs Spring protégées
                                       └──────► Customer (:8080) ──► PostgreSQL (pulsecrm)
                   ├──────► Interaction (:8081) ──► PostgreSQL (interaction_db)
                   └──────► Retention (:8083) ──► PostgreSQL (retention_db)
Interaction ──Kafka: COMPLAINT_CREATED──► Customer ──Kafka──► Sentiment ──Kafka──► Prediction
Prediction ──Kafka: CHURN_SCORE_UPDATED──► Customer + Retention
Customer ──cache-aside──► Redis (:6379 interne, profils et scores)
Retention ──Kafka: HIGH_CHURN_RISK_DETECTED──► Notification ──SMTP──► MailHog (:1025 / UI :8025)
Customer + Interaction + Prediction + Retention ──Kafka──► Analytics (:8002) ──► PostgreSQL (analytics_db)
Retention ──Kafka──► Interaction (projection pour la frise client)
Notification ──► PostgreSQL (notification_db)
```

Les cinq bases sont indépendantes ; les services partagent seulement des identifiants métier (`customerId`, `taskId`). Les routes `/api/me/**` appliquent le périmètre CLIENT, les routes `/api/admin/**` requièrent ADMIN ; les APIs Python ne sont pas exposées par nginx. Customer met en cache profil et score dans Redis (TTL 300 s par défaut), sans exposer son port. Le dashboard conserve les API REST ; les échanges métier passent par Kafka. RabbitMQ, Dapr et Kubernetes restent à réaliser.

## 9. Feuille de route détaillée (20 étapes)

Chaque étape indique l'**objectif**, les **tâches**, le **livrable** et la **validation**. Il est recommandé de les faire dans l'ordre.

---

### Phase 1 — Compléter les microservices

#### Étape 1 — Séparer le Customer Service et l'Interaction Service ✅
- **Objectif :** isoler les données clients des données d'interactions.
- **Tâches :**
  - créer un nouveau projet Spring Boot `interaction-service` ;
  - déplacer l'entité `Complaint` et ajouter `Call`, `Email`, `Offer`, `OfferResponse` ;
  - créer une base PostgreSQL dédiée `interaction_db` ;
  - le Customer Service ne garde que `Customer` (profil, abonnement) ;
  - les deux services se référencent uniquement par `customerId` (pas de clé étrangère entre bases).
- **Livrable :** 2 services, 2 bases, 2 conteneurs dans `docker-compose.yml`.
- **Validation :** créer un client, lui ajouter une réclamation via l'Interaction Service, vérifier que les tables client et interaction sont dans leurs bases respectives.

#### Étape 2 — Extraire le Sentiment Service (Python) ✅
- **Objectif :** un service dédié à l'analyse des textes.
- **Tâches :**
  - créer `sentiment-service` (FastAPI) avec `POST /sentiment` ;
  - isoler l'analyse dans `sentiment-service` (le transport Kafka interservices est ajouté à l'étape 8) ;
  - utiliser TF-IDF et régression logistique scikit-learn ;
  - renvoyer `{label, score, confidence}`.
- **Livrable :** service autonome avec tests unitaires.
- **Validation :** « Cela fait trois fois que je contacte le support et personne ne résout mon problème » est classé négatif ; « Merci, service parfait » est classé positif.
- **Limite :** le corpus français fourni est petit et sert de prototype, pas de modèle de production.

#### Étape 3 — Prédiction du churn et classification par Groq ✅
- **Objectif :** utiliser Groq pour évaluer la réclamation et les signaux du profil client.
- **Tâches :**
  - appeler l'API Groq depuis `prediction-service` ;
  - calculer un score de risque de 0 à 100 et classifier la réclamation ;
  - proposer une action/offre en français uniquement pour une réclamation négative ;
  - conserver `POST /predict` et le flux Kafka existants ;
  - réutiliser le modèle Telco historique et son scoring comme fallback à Groq, et rendre l'erreur visible.
- **Livrable :** API autonome, contrat JSON validé, tests unitaires avec appels Groq simulés et fallback Telco.
- **Configuration :** ajouter `GROQ_API_KEY` dans `.env`; `GROQ_MODEL` est configurable et vaut `openai/gpt-oss-20b` par défaut. Ne jamais commiter la clé.
- **Limite :** les appels utilisent le quota et les limites associés au compte Groq. Le texte de réclamation et les signaux de profil envoyés pour l'analyse sont transmis à Groq; les coordonnées ne le sont pas.
- **Score négatif :** si Sentiment classe le texte négativement, le score est au minimum le score précédent plus un bonus proportionnel à l'intensité (1 à 20 points), sans dépasser 100. Le score Groq est conservé s'il est supérieur.
- **Fallback :** une erreur Groq (clé absente, HTTP 429, réseau ou réponse invalide) déclenche immédiatement le calcul Telco; le type d'erreur apparaît dans les raisons affichées au dashboard. Si le modèle n'est pas chargé, les règles historiques calculent tout de même un score.
- **Modèle Telco :** `prediction-service/app/train_model.py` permet de télécharger le jeu public IBM Telco Customer Churn et de régénérer le modèle; les métriques sont enregistrées dans `prediction-service/models/metrics.json`.

#### Étape 4 — Créer le Retention Service (Spring Boot) ✅
- **Objectif :** porter toute la logique de sauvetage.
- **Tâches :**
  - déplacer `RetentionTask` hors du Customer Service, avec sa base `retention_db` ;
  - gérer les statuts : `OPEN` → `IN_PROGRESS` → `DONE` / `FAILED` ;
  - choisir une stratégie parmi `COMMERCIAL_OFFER`, `SUPPORT_CALL`, `COMMERCIAL_GESTURE` selon les signaux ;
  - enregistrer le score initial et le score après intervention (requis pour passer à `DONE`) ;
  - exposer `GET /tasks`, `PATCH /tasks/{id}`.
- **Livrable :** service autonome qui crée les tâches quand le risque dépasse 80.
- **Statuts :** `OPEN` → `IN_PROGRESS` → `DONE` ou `FAILED`. Une tâche active existante est réutilisée.

#### Étape 5 — Créer le Notification Service (Spring Boot) ✅
- **Objectif :** alerter les bonnes personnes.
- **Tâches :**
  - créer `notification-service` avec sa base (historique des envois) ;
  - envoyer des emails (MailHog en développement pour les voir sans vrai SMTP) ;
  - stocker l'historique des notifications dans `notification_db` ;
  - adresser le message au commercial (`agentEmail`) et au responsable configuré (`MANAGER_EMAIL`).
- **Livrable :** service d'envoi + page MailHog (`http://localhost:8025`).
- **Validation :** une tâche urgente génère un email « Client 125 : risque élevé de départ, intervention recommandée ».

#### Étape 6 — Créer l'Analytics Service (Python) ✅
- **Objectif :** produire les statistiques de pilotage.
- **Tâches :**
  - créer `analytics-service` (FastAPI) avec une base de lecture ;
  - consommer de façon idempotente les événements Kafka et calculer le nombre de clients à risque, la répartition LOW/MEDIUM/HIGH, le taux et le délai moyen de rétention, et la performance par commercial ;
  - exposer `GET /stats/overview`, `GET /stats/retention`, `GET /stats/agents`.
- **Livrable :** API de statistiques consommée par le dashboard.
- **Validation :** les chiffres correspondent aux données réelles.

#### Étape 7 — Compléter la mémoire de la relation client ✅
- **Objectif :** donner au commercial le contexte complet d'un client.
- **Tâches :**
  - agréger dans une vue unique (frise chronologique) appels, réclamations, emails, offres, réponses, actions de fidélisation ;
  - exposer `GET /api/customers/{id}/timeline` depuis l'Interaction Service ;
  - enregistrer l'issue de chaque action (acceptée, refusée, sans réponse).
- **Livrable :** endpoint timeline alimenté par plusieurs services.
- **Livrable :** frise chronologique accessible depuis le dashboard, avec les issues des interactions et les tâches de rétention.

---

### Phase 2 — Communication asynchrone

#### Étape 8 — Ajouter Kafka ✅
- **Objectif :** remplacer les appels REST entre services par des événements.
- **Tâches :**
  - ajouter Kafka (mode KRaft) au `docker-compose.yml` ;
  - créer les topics : `customer-events`, `interaction-events`, `prediction-events`, `retention-events` ;
  - définir le format des messages (JSON avec `eventId`, `type`, `timestamp`, `payload`) ;
  - publier `COMPLAINT_CREATED`, `SENTIMENT_ANALYZED`, `CHURN_SCORE_UPDATED`, `HIGH_CHURN_RISK_DETECTED` ;
  - rendre les consommateurs idempotents (un événement rejoué ne doit pas dupliquer une tâche).
- **Livrable :** flux d'événements complet, outil d'observation des topics (Kafka UI).
- **Validation :** une réclamation déclenche toute la chaîne sans appel REST direct entre services.

#### Étape 9 — Ajouter RabbitMQ
- **Objectif :** fiabiliser les tâches de fidélisation et les notifications.
- **Tâches :**
  - ajouter RabbitMQ (avec l'interface de gestion) ;
  - créer les files `retention.tasks` et `notifications.send`, avec accusés de réception (ack) ;
  - configurer une file des messages en échec (dead-letter) et des tentatives de renvoi ;
  - le Retention Service publie, le Notification Service consomme.
- **Livrable :** file de tâches avec reprise sur erreur.
- **Validation :** si le Notification Service est arrêté puis redémarré, les alertes en attente sont bien livrées, une seule fois.

#### Étape 10 — Ajouter Redis
- **État :** ✅ Implémentée — cache-aside du profil et du score dans `customer-service`.
- **Objectif :** accélérer les lectures fréquentes.
- **Tâches :**
  - ajouter Redis au `docker-compose.yml` ;
  - mettre en cache le score et sentiment (`score:{customerId}`) et le profil (`profile:{customerId}`), TTL par défaut 300 secondes ;
  - invalider le score après `CHURN_SCORE_UPDATED` et le profil après sa modification ;
  - utiliser le cache dans les lectures du dashboard.
- **Livrable :** lectures servies depuis Redis.
- **Validation :** la deuxième lecture produit un cache HIT ; les données mises à jour produisent un MISS ; Redis indisponible laisse l'API opérationnelle.

#### Étape 11 — Ajouter Dapr (Pub/Sub)
- **Objectif :** découpler les services des brokers.
- **Tâches :**
  - ajouter un sidecar Dapr à chaque service ;
  - déclarer les composants `pubsub` (Kafka et RabbitMQ) dans des fichiers YAML ;
  - remplacer les clients Kafka/RabbitMQ du code par les appels Dapr (`/publish`, abonnements) ;
  - garder les mêmes noms d'événements.
- **Livrable :** services qui publient et s'abonnent via Dapr uniquement.
- **Validation :** changer de broker se fait en modifiant un fichier YAML, sans toucher au code.

---

### Phase 3 — Sécurité et accès

#### Étape 12 — Ajouter l'authentification avec Keycloak
- **État :** ✅ Faite — seuls les rôles `CLIENT` et `ADMIN` sont utilisés.
- **Objectif :** protéger l'application et gérer les rôles.
- **Tâches :**
  - ajouter Keycloak et créer le realm `pulsecrm` ;
  - créer les rôles `CLIENT` et `ADMIN` ;
  - connecter le dashboard (flux OIDC) ;
  - configurer chaque service comme *resource server* qui valide le JWT ;
  - restreindre les droits (un commercial ne voit que ses clients, seul le responsable voit les statistiques globales).
- **Livrable :** connexion obligatoire, API protégées.
- **Validation :** un appel sans token renvoie 401, un appel avec un rôle insuffisant renvoie 403.

---

### Phase 4 — Cloud native

#### Étape 13 — Health checks et configuration propre
- **Objectif :** préparer les services à Kubernetes.
- **Tâches :**
  - exposer `/health` (liveness) et `/ready` (readiness) dans chaque service ;
  - externaliser toute la configuration en variables d'environnement ;
  - séparer les secrets (mots de passe, clés) de la configuration ;
  - rendre chaque service stateless et capable de s'arrêter proprement.
- **Livrable :** configuration identique dans Docker Compose et Kubernetes.
- **Validation :** un service sans base disponible se déclare « non prêt » au lieu de planter.

#### Étape 14 — Déployer sur Kubernetes
- **Objectif :** faire tourner PulseCRM dans un cluster.
- **Tâches :**
  - installer un cluster local (Minikube ou kind) ;
  - écrire pour chaque service un `Deployment`, un `Service`, un `ConfigMap` et un `Secret` ;
  - déployer PostgreSQL, Kafka, RabbitMQ, Redis et Keycloak ;
  - exposer le dashboard avec un `Ingress` ;
  - organiser les fichiers dans un dossier `k8s/` (ou un chart Helm).
- **Livrable :** application complète déployée avec `kubectl apply`.
- **Validation :** `kubectl get pods` affiche tous les Pods en `Running`, et le scénario de démonstration fonctionne.

#### Étape 15 — Ajouter l'autoscaling (HPA)
- **Objectif :** absorber les pics d'activité.
- **Tâches :**
  - définir les `requests`/`limits` CPU et mémoire de chaque Pod ;
  - créer un `HorizontalPodAutoscaler` pour les services les plus sollicités (Prediction, Sentiment) ;
  - lancer un test de charge (k6 ou Locust) ;
  - observer la création de nouveaux Pods.
- **Livrable :** configuration HPA et rapport du test de charge.
- **Validation :** sous charge, le nombre de Pods passe de 1 à plusieurs, puis redescend.

#### Étape 16 — Ajouter Istio
- **Objectif :** sécuriser et contrôler le trafic entre services.
- **Tâches :**
  - installer Istio et activer l'injection de sidecars Envoy ;
  - activer le **mTLS strict** entre services ;
  - définir des politiques d'autorisation (quel service peut appeler lequel) ;
  - configurer des règles de trafic (timeouts, reprises, répartition de trafic) ;
  - visualiser le maillage avec Kiali.
- **Livrable :** service mesh actif.
- **Validation :** un appel direct non autorisé entre deux services est refusé, et les échanges autorisés sont chiffrés.

---

### Phase 5 — Observabilité

#### Étape 17 — Ajouter les métriques avec Prometheus
- **Objectif :** collecter l'état du système.
- **Tâches :**
  - exposer les métriques de chaque service (Spring Actuator + Micrometer pour Java, `prometheus-client` pour Python) ;
  - déployer Prometheus et configurer la collecte (scrape) ;
  - ajouter des métriques métier : nombre de réclamations, scores calculés, alertes créées, durée de calcul.
- **Livrable :** Prometheus collectant tous les services.
- **Validation :** les métriques de chaque service apparaissent dans l'interface Prometheus.

#### Étape 18 — Ajouter les dashboards Grafana
- **Objectif :** superviser l'ensemble du système.
- **Tâches :**
  - déployer Grafana et le connecter à Prometheus ;
  - créer un dashboard **technique** : latence, taux d'erreurs, CPU/mémoire, nombre de Pods, retard des files ;
  - créer un dashboard **métier** : clients à risque, alertes du jour, taux de rétention ;
  - exporter les dashboards en JSON pour les versionner.
- **Livrable :** 2 dashboards Grafana importables.
- **Validation :** pendant le scénario de démonstration, les courbes réagissent en temps réel.

---

### Phase 6 — Qualité et finalisation

#### Étape 19 — Compléter le dashboard CRM
- **Objectif :** offrir une vraie interface de travail aux commerciaux.
- **Tâches :**
  - migrer vers un framework front (React ou Angular) ;
  - **fiche client détaillée** avec la frise chronologique de la relation (étape 7) ;
  - **graphiques** : évolution du score dans le temps, répartition des risques, rétention ;
  - **filtres et recherche** : par niveau de risque, offre, commercial ;
  - **gestion des tâches** par commercial (prendre, clôturer, commenter) ;
  - centre de notifications ;
  - affichage adapté au rôle (agent / responsable).
- **Livrable :** dashboard complet connecté à Keycloak.
- **Validation :** un commercial traite une alerte de bout en bout depuis l'interface.

#### Étape 20 — Rédiger la documentation finale
- **Objectif :** rendre le projet compréhensible et présentable.
- **Tâches :**
  - schéma d'architecture final (services, brokers, bases, infrastructure) ;
  - ce README mis à jour avec l'installation de la version complète ;
  - documentation d'API (OpenAPI/Swagger pour chaque service) ;
  - scénario de démonstration pas à pas (section 7) avec captures d'écran ;
  - justification de chaque technologie par rapport à la problématique (section 5) ;
  - limites connues et pistes d'amélioration.
- **Livrable :** dossier de documentation complet.
- **Validation :** une personne extérieure installe et démarre le projet en suivant uniquement la documentation.

---

### Récapitulatif

| Phase | Étapes | Ce qu'elle apporte |
|---|---|---|
| 1. Microservices | 1 à 7 | Les 7 services et la mémoire client |
| 2. Asynchrone | 8 à 11 | Kafka, RabbitMQ, Redis, Dapr |
| 3. Sécurité | 12 | Keycloak, rôles, JWT |
| 4. Cloud native | 13 à 16 | Kubernetes, autoscaling, Istio |
| 5. Observabilité | 17 à 18 | Prometheus, Grafana |
| 6. Finalisation | 19 à 20 | Dashboard complet, documentation |

## 10. Installation et démarrage (étapes 1 à 8, 10 et 12)

Compose démarre le frontend, Keycloak, Redis, les sept services métier, PostgreSQL, Kafka en mode KRaft, Kafka UI et MailHog. PostgreSQL héberge cinq bases indépendantes : `pulsecrm`, `interaction_db`, `retention_db`, `notification_db` et `analytics_db`.

| Service | Technologie | Port | Rôle |
|---|---|---|---|
| `frontend` | HTML/JS + nginx | 3000 | Dashboards CLIENT/ADMIN |
| `keycloak` | Keycloak 26.0 | 8180 | OIDC, realm `pulsecrm` et JWT |
| `customer-service` | Spring Boot 3 / Java 21 | 8080 | Clients et scores |
| `interaction-service` | Spring Boot 3 / Java 21 | 8081 | Interactions et frise client |
| `retention-service` | Spring Boot 3 / Java 21 | 8083 | Tâches de fidélisation |
| `notification-service` | Spring Boot 3 / Java 21 | 8082 | Emails et historique |
| `prediction-service` | Python 3.12 / FastAPI + Groq | 8000 | Score, catégorie et recommandation |
| `sentiment-service` | Python 3.12 / FastAPI | 8001 | Sentiment des textes |
| `analytics-service` | Python 3.12 / FastAPI | 8002 | Statistiques et read model |
| `redis` | Redis 7 | 6379 (interne, non publié) | Cache profils et scores |
| `postgres` | PostgreSQL 16 | 5432 | Cinq bases dédiées |
| `mailhog` | MailHog | 8025 (UI) | Emails de développement |
| `kafka` | Kafka KRaft | 9094 (hôte) | Événements métier |
| `kafka-ui` | Kafka UI | 8090 | Observation des topics |

### Prérequis

- [Docker Desktop](https://www.docker.com/products/docker-desktop/) (ou Docker Engine + plugin Compose v2)
- Git (optionnel)

```bash
docker --version
docker compose version
```

### Démarrage

```bash
# 1. Se placer dans le dossier qui contient docker-compose.yml
#    (si Docker répond « no configuration file provided », vous n'êtes pas dans le bon dossier :
#     lancez `ls` et vérifiez que docker-compose.yml est bien listé)
cd pulsecrm

# 2. (Optionnel) personnaliser la configuration
cp .env.example .env        # définir POSTGRES_PASSWORD, REDIS_PASSWORD et GROQ_API_KEY

# 3. Construire et démarrer tous les services en arrière-plan
docker compose up --build -d
docker compose ps
```

Le premier démarrage compile les services Java et peut prendre quelques minutes. Ouvrir :

- **Dashboard : http://localhost:3000**
- **Keycloak : http://localhost:8180**
- **MailHog : http://localhost:8025**
- **Kafka UI : http://localhost:8090** (cluster `pulsecrm`; topics `customer-events`, `interaction-events`, `prediction-events`, `retention-events`)
- API clients : http://localhost:8080/api/customers
- API réclamations : http://localhost:8081/api/customers/{customerId}/complaints
- API tâches : http://localhost:8083/api/tasks
- Documentation Prediction / Sentiment / Analytics : ports 8000 / 8001 / 8002, route `/docs`

Le contrôle de santé de PostgreSQL crée les quatre bases de service manquantes même avec un volume `pgdata` existant, sans supprimer les données. Les anciennes réclamations de `pulsecrm` ne sont pas migrées automatiquement. Si `password authentication failed` apparaît, le `POSTGRES_PASSWORD` de `.env` doit correspondre au mot de passe déjà enregistré dans le volume.

Pour consulter les logs : `docker compose logs -f`.

### Tester le scénario principal

Dans le dashboard, consulter la répartition des risques, les tâches, les notifications MailHog et la frise client. Pour créer une tâche de test, ajouter une réclamation : la prédiction et l'intervention sont déclenchées automatiquement par Kafka.

> Cela fait trois fois que je contacte le support et toujours le même problème, personne ne répond.

La tâche apparaît à partir du seuil de risque configuré (`ALERT_THRESHOLD`, 80 par défaut). Le commercial peut passer de `OPEN` à `IN_PROGRESS`, puis à `DONE` en enregistrant le score après intervention.

En ligne de commande :

```bash
# Envoyer une réclamation au client 3 dans l'Interaction Service
curl -X POST http://localhost:8081/api/customers/3/complaints \
  -H "Content-Type: application/json" \
  -d '{"text":"Troisième fois que je contacte le support, toujours le même problème, personne ne répond"}'

# Voir les tâches de rétention
curl http://localhost:8083/api/tasks

# Tester directement Prediction (GROQ_API_KEY doit être configurée)
curl -X POST http://localhost:8000/predict -H "Content-Type: application/json" \
  -d '{"customer_id":3,"plan":"Premium","complaints_30d":3,"usage_drop_pct":60,"unpaid_invoices":1,"last_comment":"Troisième fois que je contacte le support, personne ne résout mon problème","sentiment":{"label":"negative","score":-0.8,"confidence":0.9}}'
```

## 11. Score de churn

Prediction transmet à Groq la réclamation, le sentiment, le profil et les signaux disponibles. En cas d'échec, il utilise le modèle Telco historique, qui combine la probabilité de churn du modèle avec les signaux de réclamation, usage, impayés, offres ignorées et sentiment. Le détail client indique la source de chaque résultat et inclut l'erreur Groq lors d'un fallback. Le sentiment négatif garde son bonus minimum par rapport au score précédent. Niveaux du dashboard : **LOW** < 50, **MEDIUM** de 50 à 79, **HIGH** ≥ 80. Le score Telco s'appuie sur un dataset public et n'est pas calibré sur les clients PulseCRM.

## 12. Commandes, tests et dépannage

### Commandes utiles

```bash
docker compose ps                            # état des services
docker compose logs -f interaction-service   # logs d'un service
docker compose down                          # arrêter
docker compose up --build interaction-service # reconstruire un seul service
```

### Tests

```bash
# Python : exécuter pytest dans chacun des dossiers sentiment-service,
# prediction-service et analytics-service.
# Java : exécuter mvn test dans customer-service, interaction-service,
# retention-service et notification-service.
```

### Dépannage

| Problème | Solution |
|---|---|
| `ModuleNotFoundError: No module named 'app'` | Reconstruire le service concerné : `docker compose build <service>`, puis `docker compose up -d <service>`. |
| `no configuration file provided: not found` | Vous n'êtes pas dans le dossier contenant `docker-compose.yml`. |
| `port is already allocated` | Un port utilisé (3000, 8000–8003, 8080–8083) est déjà occupé : arrêter l'autre programme ou changer le port publié dans `docker-compose.yml`. |
| Erreur 500 pendant le calcul du score | Vérifier les logs Customer, Prediction, Sentiment et Interaction, ainsi que l'état des services avec `docker compose ps`. |
| Statistiques indisponibles | Vérifier `analytics-service` et sa base `analytics_db`. |
| Changement de mot de passe PostgreSQL sans effet | Le volume conserve l'ancien mot de passe ; mettre `.env` en cohérence avec ce volume. Ne pas supprimer le volume si les données doivent être gardées. |

## 13. Structure du projet

**Actuelle**

```
pulsecrm/
├── docker-compose.yml
├── .env.example
├── frontend/             # dashboard (index.html + nginx)
├── customer-service/     # Spring Boot (profils et scores)
├── interaction-service/  # Spring Boot (interactions et frise)
├── retention-service/    # Spring Boot (tâches)
├── notification-service/ # Spring Boot (emails)
├── prediction-service/   # FastAPI (prédiction via Groq)
├── sentiment-service/    # FastAPI (sentiment)
├── analytics-service/    # FastAPI (statistiques)
├── postgres/init/         # création initiale des bases
```

**Cible (version complète)**

```
pulsecrm/
├── docker-compose.yml          # environnement de développement
├── frontend/                   # dashboard (React ou Angular)
├── services/
│   ├── customer-service/       # Spring Boot
│   ├── interaction-service/    # Spring Boot
│   ├── retention-service/      # Spring Boot
│   ├── notification-service/   # Spring Boot
│   ├── prediction-service/     # Python
│   ├── sentiment-service/      # Python
│   └── analytics-service/      # Python
├── dapr/                       # composants pub/sub
├── k8s/                        # manifestes Kubernetes (ou chart Helm)
├── istio/                      # politiques mTLS et trafic
├── monitoring/                 # configuration Prometheus + dashboards Grafana
└── docs/                       # architecture, API, démonstration
```
