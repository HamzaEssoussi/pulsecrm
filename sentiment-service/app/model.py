from functools import lru_cache

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.pipeline import FeatureUnion, Pipeline
from sklearn.linear_model import LogisticRegression

TRAINING_EXAMPLES = [
    ("Cela fait trois fois que je contacte le support et personne ne résout mon problème", "negative"),
    ("Le problème revient toujours et le service est très lent", "negative"),
    ("Je suis déçu, ma réclamation n'a jamais été traitée", "negative"),
    ("Je veux résilier, personne ne répond au téléphone", "negative"),
    ("C'est inacceptable, la panne continue depuis hier", "negative"),
    ("Le support est injoignable et je suis très mécontent", "negative"),
    ("Encore une erreur sur ma facture, c'est vraiment mauvais", "negative"),
    ("Je suis en colère, rien ne fonctionne correctement", "negative"),
    ("Je n'arrive jamais à joindre quelqu'un pour m'aider", "negative"),
    ("Je souhaite annuler mon abonnement après ce mauvais service", "negative"),
    ("Le réseau est nul et la connexion coupe sans arrêt", "negative"),
    ("Je demande un remboursement, le service est décevant", "negative"),
    ("Merci, service parfait", "positive"),
    ("Je suis très satisfait, tout fonctionne rapidement", "positive"),
    ("Excellent service, mon problème a été réglé rapidement", "positive"),
    ("Le support a été très aimable et efficace", "positive"),
    ("Je suis content de mon abonnement, merci beaucoup", "positive"),
    ("La connexion est rapide et la qualité est excellente", "positive"),
    ("Bravo à l'équipe, votre aide a été parfaite", "positive"),
    ("Tout est impeccable, je recommande ce service", "positive"),
    ("Merci pour votre réponse rapide et votre professionnalisme", "positive"),
    ("Très bonne expérience, le problème est résolu", "positive"),
    ("Le service est super et le personnel très gentil", "positive"),
    ("Je renouvelle mon abonnement avec plaisir", "positive"),
    ("Je vous contacte au sujet de mon abonnement", "neutral"),
    ("Voici les informations demandées pour mon dossier", "neutral"),
    ("Mon contrat se termine à la fin du mois", "neutral"),
    ("Pouvez-vous me confirmer la date de mon prochain prélèvement", "neutral"),
    ("Je souhaite connaître les horaires du service client", "neutral"),
    ("Merci de m'envoyer une copie de ma facture", "neutral"),
    ("J'ai changé mon adresse cette semaine", "neutral"),
    ("Mon numéro de client est indiqué dans le formulaire", "neutral"),
    ("Je voudrais obtenir des renseignements sur les offres", "neutral"),
    ("Le technicien est passé mardi à mon domicile", "neutral"),
    ("Je viens de recevoir votre message", "neutral"),
    ("Mon abonnement comprend deux lignes mobiles", "neutral"),
]


@lru_cache(maxsize=1)
def get_model() -> Pipeline:
    word_features = TfidfVectorizer(
        analyzer="word",
        ngram_range=(1, 2),
        strip_accents="unicode",
        sublinear_tf=True,
    )
    char_features = TfidfVectorizer(
        analyzer="char_wb",
        ngram_range=(3, 5),
        strip_accents="unicode",
        sublinear_tf=True,
    )
    model = Pipeline(
        [
            ("features", FeatureUnion([("words", word_features), ("chars", char_features)])),
            ("classifier", LogisticRegression(C=4.0, max_iter=1000, random_state=42)),
        ]
    )
    texts, labels = zip(*TRAINING_EXAMPLES)
    return model.fit(list(texts), list(labels))


def analyze_sentiment(text: str) -> dict[str, float | str]:
    model = get_model()
    probabilities = model.predict_proba([text])[0]
    classes = model.named_steps["classifier"].classes_
    scores = dict(zip(classes, probabilities))
    label = str(classes[int(probabilities.argmax())])
    score = float(scores.get("positive", 0.0) - scores.get("negative", 0.0))
    confidence = float(probabilities.max())
    return {
        "label": label,
        "score": round(score, 4),
        "confidence": round(confidence, 4),
    }
