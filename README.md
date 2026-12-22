# PulseCRM

CRM prédictif qui repère les clients à risque, conserve l'historique de leurs interactions et déclenche des actions de fidélisation.

## Architecture actuelle

Le projet comprend sept services métier, un frontend, PostgreSQL, Kafka et MailHog. Le dashboard utilise les API REST ; les événements métier circulent par Kafka.

| Service | Technologie | Port | Responsabilité |
|---|---|---:|---|
| `frontend` | HTML/JavaScript + nginx | 3000 | Dashboard : clients, alertes et frise client |
| `customer-service` | Spring Boot / Java 21 | 8080 | Profil, abonnement et score client |
| `interaction-service` | Spring Boot / Java 21 | 8081 | Réclamations, appels, emails, offres et réponses |
| `retention-service` | Spring Boot / Java 21 | 8083 | Tâches de fidélisation et statuts |
| `notification-service` | Spring Boot / Java 21 | 8082 | Historique et envoi des alertes email |
| `prediction-service` | FastAPI / Groq API | 8000 | Score de churn, catégorie et recommandation d'action |
| `sentiment-service` | FastAPI / scikit-learn | 8001 | Sentiment des textes en français |
| `analytics-service` | FastAPI / SQLAlchemy | 8002 | Statistiques à partir des événements métier |
| `postgres` | PostgreSQL 16 | 5432 | Une base par service persistant |
| `mailhog` | MailHog | 1025 / 8025 | SMTP local et consultation des emails |
| `kafka` | Apache Kafka KRaft | 9094 | Transport des événements métier |
| `kafka-ui` | Kafka UI | 8090 | Observation des topics |

Bases PostgreSQL : `pulsecrm` (Customer), `interaction_db`, `retention_db`, `notification_db` et `analytics_db`. Les services se réfèrent au client par `customerId` ; aucune clé étrangère ne relie leurs bases.

### Flux principal

1. Une réclamation est enregistrée par Interaction Service.
2. Interaction publie `COMPLAINT_CREATED`; Customer enrichit l'événement avec le profil et publie `PREDICTION_REQUESTED`.
3. Sentiment analyse le texte et publie `SENTIMENT_ANALYZED`; Prediction envoie le texte et les signaux utiles du profil client à Groq pour obtenir le score, la catégorie et, si la réclamation est négative, une recommandation.
4. Customer enregistre le score. Au seuil configuré (80 par défaut), Retention crée une tâche de façon idempotente et inclut la catégorie et l'offre recommandée dans le message de notification.
5. Notification consomme l'alerte et envoie un email via MailHog. Analytics consomme les événements pour alimenter ses statistiques.
6. La frise Interaction reçoit aussi les mises à jour des tâches de rétention par Kafka.

## Démarrer

Prérequis : Docker Desktop (ou Docker Engine avec Compose v2).

```powershell
Copy-Item .env.example .env   # optionnel : ajuster ensuite les variables
# Définir GROQ_API_KEY dans .env avant d'utiliser la prédiction
docker compose up --build -d
docker compose ps
```

Le premier démarrage compile les services Java et peut prendre quelques minutes.
La clé Groq n'est pas incluse : ajoutez votre clé `GROQ_API_KEY` dans `.env` (ne la commitez pas). Le modèle par défaut est `openai/gpt-oss-20b`, modifiable avec `GROQ_MODEL`. Le texte de réclamation et les signaux de profil transmis au modèle sont envoyés à l'API Groq ; les coordonnées client ne le sont pas. Les quotas et limites de l'offre Groq dépendent du compte.

- Dashboard : http://localhost:3000
- MailHog : http://localhost:8025
- Kafka UI : http://localhost:8090
- Documentation Prediction : http://localhost:8000/docs
- Sentiment : http://localhost:8001/docs
- Analytics : http://localhost:8002/docs
- API Customer : http://localhost:8080/api/customers
- API Interaction : http://localhost:8081
- API Retention : http://localhost:8083/api/tasks

Pour arrêter sans supprimer les données : `docker compose down`. **Ne pas utiliser `docker compose down -v`** si les données PostgreSQL doivent être conservées.

Le contrôle de santé de PostgreSQL crée les bases manquantes même si le volume existe déjà. Il ne modifie pas le mot de passe déjà enregistré dans un volume : `POSTGRES_PASSWORD` dans `.env` doit correspondre à ce mot de passe. Les anciennes données de réclamation dans une ancienne base Customer ne sont pas migrées automatiquement.

## APIs principales

| Méthode | Route | Service |
|---|---|---|
| `GET`, `POST` | `/api/customers` | Customer |
| `POST` | `/api/customers/{id}/refresh` | Customer |
| `GET`, `POST` | `/api/customers/{id}/complaints` | Interaction |
| `POST` | `/api/customers/{id}/calls`, `/emails`, `/offers` | Interaction |
| `POST` | `/api/customers/{id}/offers/{offerId}/responses` | Interaction |
| `GET` | `/api/customers/{id}/timeline` | Interaction |
| `GET` | `/api/tasks` | Retention |
| `PATCH` | `/api/tasks/{id}` | Retention |
| `POST` | `/sentiment` | Sentiment |
| `POST` | `/predict` | Prediction |
| `GET` | `/stats/overview`, `/stats/retention`, `/stats/agents` | Analytics |

Exemple : ajouter une réclamation. La mise à jour du score et la création éventuelle d'une tâche sont déclenchées automatiquement :

```powershell
Invoke-RestMethod -Method Post `
  -Uri http://localhost:8081/api/customers/3/complaints `
  -ContentType 'application/json' `
  -Body '{"text":"Cela fait trois fois que je contacte le support, personne ne résout mon problème"}'

```

Dans Kafka UI, sélectionner le cluster `pulsecrm`, puis consulter `interaction-events`, `customer-events`, `prediction-events` et `retention-events`. Les messages utilisent l'enveloppe JSON `{eventId, type, timestamp, payload}`. Les tâches suivent `OPEN → IN_PROGRESS → DONE` ou `FAILED`.

## Analyse et limites

- **Sentiment** : TF-IDF (n-grammes de mots et de caractères) et régression logistique, entraînés sur un petit corpus français de démonstration. Les tests couvrent les phrases négative et positive de la feuille de route ; le corpus n'est pas représentatif d'un usage de production.
- **Churn et réclamations** : Prediction utilise Groq en priorité pour le score, la catégorie et la recommandation. Si Groq échoue (clé absente, HTTP 429, erreur réseau ou réponse invalide), le service applique l'ancien modèle Telco (régression logistique) et son calcul de score par signaux. L'erreur Groq est enregistrée dans les raisons de prédiction; la source (`groq`, `telco` ou `rules`) est visible dans les détails du client. Sans modèle Telco chargé, le scoring historique par règles reste disponible.
- **Modèle de repli** : modèle entraîné sur le jeu public IBM Telco Customer Churn avec `prediction-service/app/train_model.py`; ses métriques sont dans `prediction-service/models/metrics.json`. Pour le réentraîner, exécuter `python -m app.train_model --download` depuis `prediction-service`. Il sert uniquement de repli à Groq.
- **Limite Groq** : une erreur Groq, y compris HTTP 429, déclenche immédiatement le fallback au lieu de bloquer la chaîne Kafka en attente d'un quota. Les reprises Kafka restent réservées aux erreurs de traitement non récupérées.
- **Analytics** : read model alimenté par les événements Kafka. `POST /api/events` reste disponible pour l'ingestion manuelle et les tests.

## Tests

Les tests Python de Prediction simulent l'API Groq et ne nécessitent pas de clé réelle. Les tests Python sont définis dans `sentiment-service`, `prediction-service` et `analytics-service`. Les tests Java sont dans les quatre projets Spring Boot. Exemple pour un service Python :

```powershell
docker run --rm -v "${PWD}\sentiment-service:/srv" -w /srv python:3.12-slim `
  sh -c "pip install -r requirements.txt && python -m pytest -q"
```

Pour les services Java, exécuter `mvn test` depuis chaque dossier de service (Java 21 et Maven requis). `docker compose build` vérifie également la construction des images.

## Structure

```text
frontend/
customer-service/
interaction-service/
retention-service/
notification-service/
prediction-service/
sentiment-service/
analytics-service/
postgres/init/
docker-compose.yml
```
