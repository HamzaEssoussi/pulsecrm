# PulseCRM

PulseCRM est une application CRM distribuée conçue pour centraliser les clients, suivre leurs interactions, analyser le risque de churn et déclencher des actions de fidélisation. Le projet combine une interface web, des services métier REST, Apache Kafka, PostgreSQL, Redis, Keycloak et des services d'intelligence artificielle.

## Fonctionnalités implémentées

### Gestion des clients

- Création, consultation et actualisation des profils clients.
- Calcul d'indicateurs métier : réclamations sur 30 jours, baisse d'utilisation, factures impayées, offres ignorées et ancienneté.
- Consultation de son profil pour un compte `CLIENT`.
- Consultation de tous les clients, de leurs scores et des statistiques pour un compte `ADMIN`.
- Modification limitée du nom, du téléphone et de l'adresse pour un client.
- Mise en cache des profils et scores avec Redis.

### Interactions et réclamations

- Création et consultation des réclamations.
- Suivi des appels, emails, offres et réponses aux offres.
- Changements de statut administrateur : `NOUVELLE`, `EN_COURS`, `RESOLUE` ou `FERMEE`.
- Frise chronologique regroupant réclamations, interactions, offres, réponses et tâches de fidélisation.
- Publication d'événements Kafka pour chaque action prise en charge.

### Analyse prédictive

- Analyse du sentiment des réclamations en français.
- Prédiction du risque de churn avec Groq lorsque la clé API est configurée.
- Repli sur un modèle de régression logistique entraîné sur le jeu IBM Telco Customer Churn.
- Repli final par règles métier si le modèle Telco n'est pas disponible.
- Identification du type de réclamation, négativité du texte, offre recommandée et raisons du score.
- Seuil d'alerte configurable avec `ALERT_THRESHOLD`, fixé à `80` par défaut.

### Fidélisation et notifications

- Création automatique et idempotente d'une tâche de fidélisation au-dessus du seuil d'alerte.
- Cycle de vie des tâches : `OPEN`, `IN_PROGRESS`, `DONE` ou `FAILED`.
- Notifications internes persistées et notifications email envoyées via MailHog.
- Envoi manuel d'une notification depuis l'interface administrateur.
- Historique des notifications consultable par les clients autorisés.

### Sécurité

- Authentification OpenID Connect avec Keycloak.
- Authorization Code Flow avec PKCE S256 côté navigateur.
- Vérification de la signature JWT, de l'émetteur et des rôles.
- Séparation des droits `CLIENT` et `ADMIN`.
- Association d'un compte client à un profil par l'attribut Keycloak `customer_id`.
- Protection des routes métier côté services Spring.

### Analytics et exploitation

- Read model alimenté par les événements Kafka.
- Vue d'ensemble des clients, du risque, des interactions et des tâches actives.
- Statistiques de rétention.
- Répartition des clients par agent.
- Kafka UI pour l'observation des topics.
- Endpoints `/health` et `/ready` sur les services concernés.
- Démonstration Playwright enregistrée sous forme de vidéo webm.

## Architecture globale

```mermaid
flowchart LR
    U[Utilisateur] -->|OIDC/PKCE| KC[Keycloak]
    U -->|Navigateur| NG[Nginx / Frontend]
    NG --> CS[Customer Service]
    NG --> IS[Interaction Service]
    NG --> RS[Retention Service]
    NG --> NS[Notification Service]
    NG --> AS[Analytics Service]

    CS <--> PG1[(PostgreSQL pulsecrm)]
    IS <--> PG2[(PostgreSQL interaction_db)]
    RS <--> PG3[(PostgreSQL retention_db)]
    NS <--> PG4[(PostgreSQL notification_db)]
    AS <--> PG5[(PostgreSQL analytics_db)]
    CS <--> RD[(Redis)]

    IS -->|interaction-events| KF[Apache Kafka]
    CS -->|customer-events| KF
    SENT[Sentiment Service] -->|prediction-events| KF
    PRED[Prediction Service] -->|prediction-events| KF
    KF --> CS
    KF --> RS
    KF --> NS
    KF --> AS
    KF --> SENT
    KF --> PRED

    NS --> MH[MailHog SMTP]
    PRED -->|optionnel| GROQ[Groq API]
```

### Responsabilités des composants

| Composant | Technologie | Port local | Rôle |
|---|---|---:|---|
| Frontend | HTML, CSS, JavaScript, nginx | 3000 | Interfaces client/admin et proxy REST |
| Keycloak | Keycloak 26 | 8180 | Authentification, rôles et émission JWT |
| Customer | Spring Boot 3 / Java 21 | 8080 | Profils, onboarding, scores, cache et sécurité |
| Interaction | Spring Boot 3 / Java 21 | 8081 | Réclamations, appels, emails, offres et timeline |
| Retention | Spring Boot 3 / Java 21 | 8083 | Tâches de fidélisation |
| Notification | Spring Boot 3 / Java 21 | 8082 | Notifications persistées et emails |
| Prediction | FastAPI / Python | 8000 | Score Groq ou modèle de repli |
| Sentiment | FastAPI / Python / scikit-learn | 8001 | Classification du sentiment |
| Analytics | FastAPI / Python / SQLAlchemy | 8002 | Agrégats issus des événements |
| PostgreSQL | PostgreSQL 16 | 5433 publié | Données persistantes séparées par base |
| Redis | Redis 7 | interne | Cache des profils et scores |
| Kafka | Apache Kafka 3.9 KRaft | 9094 publié | Bus d'événements |
| Kafka UI | Kafka UI | 8090 | Exploration des messages |
| MailHog | MailHog | 8025 / 1025 | SMTP local et consultation des emails |

## Flux de traitement d'une réclamation

```mermaid
sequenceDiagram
    participant C as Client
    participant I as Interaction
    participant K as Kafka
    participant CU as Customer
    participant S as Sentiment
    participant P as Prediction
    participant R as Retention
    participant N as Notification

    C->>I: POST réclamation
    I->>I: Persiste la réclamation
    I->>K: COMPLAINT_CREATED
    K->>CU: Consommation
    CU->>CU: Charge le profil client
    CU->>K: PREDICTION_REQUESTED
    K->>S: Consommation
    S->>S: Analyse du sentiment
    S->>K: SENTIMENT_ANALYZED
    K->>P: Consommation
    P->>P: Groq, Telco ou règles
    P->>K: CHURN_SCORE_UPDATED
    K->>CU: Actualise le score et le cache
    K->>R: Évalue le seuil d'alerte
    alt Score >= seuil
        R->>R: Crée ou retrouve la tâche
        R->>K: HIGH_CHURN_RISK_DETECTED
        K->>N: Consommation
        N->>N: Persiste la notification
        N->>MailHog: Envoie l'email
    end
```

Les événements utilisent une enveloppe JSON contenant `eventId`, `type`, `timestamp` et `payload`. Les producteurs dérivent des identifiants déterministes pour éviter certains doublons lors du traitement.

### Topics Kafka

| Topic | Principaux événements |
|---|---|
| `interaction-events` | `COMPLAINT_CREATED`, appels, emails, offres et réponses |
| `customer-events` | `CUSTOMER_CREATED`, `PREDICTION_REQUESTED` |
| `prediction-events` | `SENTIMENT_ANALYZED`, `CHURN_SCORE_UPDATED` |
| `retention-events` | `HIGH_CHURN_RISK_DETECTED` et mises à jour de tâches |

## Architecture des données

Chaque service Spring possède sa propre base PostgreSQL ou son propre schéma logique. Les services communiquent via Kafka ou via des identifiants métier `customerId`; aucune dépendance directe n'est créée par une clé étrangère inter-base.

| Base | Données principales |
|---|---|
| `pulsecrm` | profils, abonnements, indicateurs et score courant |
| `interaction_db` | réclamations, appels, emails, offres et réponses |
| `retention_db` | tâches de fidélisation |
| `notification_db` | notifications persistées |
| `analytics_db` | historique des événements utilisés comme read model |

Redis contient :

- `profile:{customerId}` : profil cache-aside avec TTL configurable.
- `score:{customerId}` : score, niveau de risque, sentiment et date de mise à jour.

Le TTL par défaut est de 300 secondes. Une indisponibilité Redis ne bloque pas la lecture PostgreSQL.

## Modèles et stratégie de prédiction

### Sentiment

Le service utilise une régression logistique entraînée au démarrage sur un petit corpus français interne. Les caractéristiques combinent des vecteurs TF-IDF de mots (1 à 2-grammes) et de caractères (3 à 5-grammes).

Le corpus est adapté aux démonstrations de l'application et ne constitue pas un jeu de données représentatif d'une utilisation production.

### Churn

La chaîne de prédiction applique les sources dans cet ordre :

1. **Groq** : score, catégorie de réclamation, offre recommandée et explication.
2. **Modèle Telco** : régression logistique entraînée sur le jeu IBM Telco Customer Churn.
3. **Règles métier** : réclamations, baisse d'utilisation, impayés, offres ignorées et sentiment négatif.

Les métriques enregistrées pour le modèle Telco sont :

| Mesure | Valeur |
|---|---:|
| Accuracy | 71,89 % |
| Precision | 48,20 % |
| Recall | 78,61 % |
| ROC-AUC | 82,31 % |

Les métriques ne garantissent pas les performances sur de nouveaux clients ou sur des données françaises réelles.

## Authentification et rôles

Deux rôles sont définis dans le realm Keycloak `pulsecrm` :

| Rôle | Autorisations |
|---|---|
| `CLIENT` | Profil personnel limité, réclamations personnelles, notifications personnelles |
| `ADMIN` | Liste des clients, scores, réclamations, tâches, notifications et statistiques |

Comptes de développement définis dans le realm :

| Identifiant | Rôle | `customer_id` |
|---|---|---:|
| `admin` | `ADMIN` | aucun |
| `client1` | `CLIENT` | 1 |
| `client2` | `CLIENT` | 2 |

Le mot de passe de développement est réservé à l'environnement local et ne doit pas être utilisé hors démonstration.

## Démarrage avec Docker Compose

### Prérequis

- Docker Desktop ou Docker Engine avec Compose v2.
- Un fichier `.env` basé sur `.env.example`.
- Une clé Groq facultative pour activer le fournisseur principal.

### Initialisation

PowerShell :

```powershell
Copy-Item .env.example .env
```

Définir au minimum :

```dotenv
POSTGRES_PASSWORD=change-me
REDIS_PASSWORD=change-me
KEYCLOAK_ADMIN=admin
KEYCLOAK_ADMIN_PASSWORD=change-me
GROQ_API_KEY=
```

Puis démarrer :

```powershell
docker compose up --build -d
docker compose ps
```

### URLs locales

| Interface | URL |
|---|---|
| Application | http://localhost:3000 |
| Keycloak | http://localhost:8180 |
| MailHog | http://localhost:8025 |
| Kafka UI | http://localhost:8090 |
| Prediction Swagger | http://localhost:8000/docs |
| Sentiment Swagger | http://localhost:8001/docs |
| Analytics Swagger | http://localhost:8002/docs |
| Customer API | http://localhost:8080 |
| Interaction API | http://localhost:8081 |
| Retention API | http://localhost:8083 |
| Notification API | http://localhost:8082 |

Arrêt :

```powershell
docker compose down
```

L'option `down -v` supprime les volumes PostgreSQL et Kafka. Elle ne doit être utilisée que pour réinitialiser entièrement l'environnement.

## Déploiement Kubernetes avec Kind

Les manifests sous `k8s/` déploient :

- le namespace `pulsecrm`;
- PostgreSQL via StatefulSet;
- Kafka, MailHog;
- Customer, Interaction, Retention, Notification, Prediction, Sentiment, Analytics et Frontend;
- un Ingress nginx vers le frontend.

L'environnement fourni sous `k8s/` ne contient pas actuellement les manifestes de déploiement pour Keycloak et Redis. Compose reste donc le chemin complet documenté pour toutes les fonctionnalités. Les manifests Kubernetes doivent être complétés avant un déploiement comprenant les flux OIDC et Redis.

Création du cluster Kind :

```powershell
kind create cluster --name pulsecrm --config kind-config.yaml
kubectl apply -f k8s/00-namespace.yaml
kubectl apply -f k8s/01-configmaps.yaml
kubectl apply -f k8s/02-secret.yaml
kubectl apply -f k8s/03-infrastructure.yaml
kubectl apply -f k8s/04-apps.yaml
kubectl get pods -n pulsecrm
```

Remplacer les valeurs encodées de `k8s/02-secret.yaml` par des secrets propres à l'environnement avant toute utilisation. Ne jamais committer un secret réel.

## Principales API

La plupart des appels navigateur passent par nginx sur `http://localhost:3000/api/...`.

| Domaine | Routes implémentées |
|---|---|
| Profil client | `GET/PUT /api/me/profile` |
| Réclamations client | `GET/POST /api/me/complaints`, `GET /api/me/complaints/{id}` |
| Notifications client | `GET /api/me/notifications` |
| Administration clients | `GET /api/admin/customers`, `GET /api/admin/customers/{id}/score` |
| Administration réclamations | `GET /api/admin/complaints`, `PUT /api/admin/complaints/{id}/status` |
| Administration notifications | `GET/POST /api/admin/notifications` |
| Statistiques | `GET /api/admin/stats`, `GET /stats/overview`, `GET /stats/retention`, `GET /stats/agents` |
| Modèle | `GET /api/admin/model-info`, `GET /model/info` |
| Interactions | `POST` appels, emails, offres et réponses sous `/api/customers/{customerId}/...` |
| Timeline | `GET /api/customers/{customerId}/timeline` |
| Tâches | `GET/PATCH /api/tasks`, `GET/PATCH /api/admin/tasks/{id}` |
| Sentiment | `POST /sentiment` |
| Prédiction | `POST /predict` |

## Tests

La couverture contient des tests unitaires et d'intégration pour les services Java et Python.

PowerShell, tests Python :

```powershell
docker run --rm -v "${PWD}\sentiment-service:/srv" -w /srv python:3.12-slim `
  sh -c "pip install -r requirements.txt && python -m pytest -q"

docker run --rm -v "${PWD}\prediction-service:/srv" -w /srv python:3.12-slim `
  sh -c "pip install -r requirements.txt && python -m pytest -q"

docker run --rm -v "${PWD}\analytics-service:/srv" -w /srv python:3.12-slim `
  sh -c "pip install -r requirements.txt && python -m pytest -q"
```

Tests Java :

```powershell
Push-Location customer-service; mvn test; Pop-Location
Push-Location interaction-service; mvn test; Pop-Location
Push-Location retention-service; mvn test; Pop-Location
Push-Location notification-service; mvn test; Pop-Location
```

## Démonstration Playwright

À partir du dossier `demo` :

```powershell
npm install
node demo.mjs
```

L'application doit être accessible sur `http://localhost:3000` et Kafka UI sur `http://localhost:8090`. La vidéo est enregistrée dans `demo/demo-video`.

## Structure du dépôt

```text
frontend/                 Interface web et proxy nginx
keycloak/                 Realm PulseCRM importé au démarrage
customer-service/         Profil, score, cache Redis et sécurité
interaction-service/      Réclamations, interactions et timeline
retention-service/        Tâches de fidélisation
notification-service/     Notifications et SMTP
prediction-service/       Prédiction, Groq et modèle de repli
sentiment-service/        Analyse du sentiment
analytics-service/        Read model et statistiques
postgres/init/            Création des bases secondaires
dapr/                     Composant pub/sub Dapr côté sentiment
k8s/                      Namespace, infrastructure et applications Kubernetes
demo/                     Démonstration automatisée Playwright
docker-compose.yml        Assemblage local complet
```

## Limites actuelles

- La prédiction repose sur un corpus de sentiment limité et sur des données de démonstration.
- Groq dépend d'une clé API, d'un quota externe et d'une disponibilité réseau.
- Les performances du modèle Telco peuvent être insuffisantes sur des clients réels.
- Redis améliore les lectures mais n'est pas répliqué dans cette configuration.
- Kafka utilise une configuration à un seul nœud et un seul broker.
- PostgreSQL utilise plusieurs bases sur une seule instance locale.
- Les manifestes Kubernetes ne déploient pas encore Keycloak et Redis.
- La configuration Kubernetes locale utilise des données et des images locales à importer avec Kind.
- Le README décrit uniquement les capacités présentes dans le code et les manifests actuels.
