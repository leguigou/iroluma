# Sortie sur Google Play

**Brouillon, à relire par une personne avant tout envoi à Google.** Les règles viennent des pages d'aide de Google, lues par extraits en janvier 2027 : les confirmer dans la Play Console. Sources en bas de page.

## 1. Deux versions, les mêmes fonctions

| | Site | Google Play |
|---|---|---|
| Cadres et pellicules du moment, parrainage, QR Codes Premium, bêta-test | oui | oui |
| Achat de Premium | non | oui, par Google Play |
| Mise à jour intégrée, droit d'installer des applications | oui | **non, interdit par Google** |
| « Voir les conditions » du parrainage | `/debloquer/` | `/debloquer/?magasin` : ni autre achat, ni APK |

Construire : `GITHUB_RUN_NUMBER=<numéro> ./gradlew :app:bundleRelease -Piroluma.store=play`. Le fichier sort dans `app/build/outputs/bundle/release/`. Avec la clé privée dans les secrets GitHub, chaque compilation le dépose signé sous le nom `iroluma-google-play`. Chaque envoi à Google demande un numéro plus grand que le précédent.

### Risques à connaître
- **QR Codes Premium.** Google impose ses achats pour tout contenu numérique payant. Un code offert n'est ni autorisé ni interdit noir sur blanc dans ce que nous avons lu. Règle à tenir : **ne jamais vendre un QR Code**, ni l'annoncer dans l'application.
- **Parrainage récompensé.** Google interdit de gonfler les installations avec des récompenses, et vise surtout les applications dont c'est le rôle principal. Un parrainage interne n'est pas cité. En cas de remarque : le fermer dans `/adminluma/parrains/`, sans nouvelle version.
- **Page d'invitation `/i/`.** Elle propose l'APK du site. Une fois la fiche Google Play en ligne, son bouton doit y mener.
- Un téléphone qui a les deux versions compte pour deux : Android donne un identifiant différent à chacune.

## 2. Politique de confidentialité

Page : `site/confidentialite/index.html`, en français et en anglais, ouverte par Paramètres, « Confidentialité », « Lire la politique complète ». Google demande son adresse dans la Play Console **et** dans l'application, sans connexion ni PDF.

À compléter, aux deux endroits (français et anglais), dans les passages surlignés :
1. nom de l'éditeur, le même que sur la fiche Google Play ;
2. adresse de contact ;
3. hébergeur du site et pays.

Journal des visites : 30 jours, appliqués par `server/journal.py`. **À vérifier sur le serveur** : si Dokploy ou Traefik note aussi les visites (journal d'accès, « Requests »), le couper ou le limiter à 30 jours ; sinon la page dit faux.

Puis : relecture par un professionnel (RGPD, bases légales, durées), retirer le bandeau « Brouillon » et la ligne `noindex`, mettre la date à jour, ajouter la page à `site/sitemap.xml`.

À trancher avec ce professionnel : parrainage, QR Codes Premium et messages de bêta-test n'ont pas de durée de garde. Le RGPD en demande une.

### Répondre à une demande d'effacement
- Parrainage : `/adminluma/parrains/`, « Effacer un parrainage », avec le lien d'invitation. Un filleul qui n'est pas parrain ne peut pas être retrouvé : rien ne le nomme.
- QR Code Premium : `/adminluma/`, chercher le pense-bête, « Effacer le nom ».
- Bêta-test : `/adminluma/beta/`, effacer le téléphone, puis ses messages.

## 3. Formulaire « Sécurité des données »

| Question | Réponse proposée |
|---|---|
| L'application collecte ou partage-t-elle des données ? | Oui |
| Données chiffrées pendant l'envoi ? | Oui (HTTPS) |
| Peut-on demander l'effacement ? | Oui, par l'adresse de contact ; le bêta-test s'efface aussi dans l'application |
| Création de compte ? | Non |

| Type de données | Collecté | Partagé | Facultatif | But | D'où |
|---|---|---|---|---|---|
| Nom (un surnom en fait partie) | oui | non | oui | Fonctions de l'application | bêta-test |
| Interactions avec l'application | oui | non | oui | Analyse | bêta-test, totaux par jour |
| Autre contenu créé par l'utilisateur | oui | non | oui | Fonctions, analyse | messages du bêta-test |
| Journaux de plantage | oui | non | oui | Analyse | bêta-test |
| Diagnostics | oui | non | **non** | Analyse | journal du bêta-test, et bibliothèque d'achats de Google, qui n'a pas de réglage |
| Identifiants de l'appareil ou autres | oui | non | oui | Fonctions, prévention de la fraude | empreinte du téléphone, numéro d'installation |
| Photos, vidéos, son | **non** | non | | | traités sur le téléphone ; place et contours des visages repérés sur le téléphone avec un objectif beauté, jamais gardés ni envoyés ; personne n'est identifié |
| Position | **non** | non | | | |

À vérifier dans la Play Console :
- l'adresse IP notée dans le journal du site : nous n'avons pas trouvé de ligne qui la nomme ;
- « historique des achats » : l'application le lit auprès de Google sans nous l'envoyer. Proposition : non collecté ;
- ce que Google demande de déclarer pour sa bibliothèque d'achats : rien trouvé d'officiel.

## 4. Autres déclarations

- Publicité : aucune. Accès réservé : non, tout s'ouvre sans compte ; pour montrer Premium aux examinateurs, leur donner un QR Code créé pour eux.
- Public visé : 13 ans et plus, proposition qui évite les règles propres aux enfants.
- Classement du contenu : questionnaire à remplir ; ni violence, ni échange entre utilisateurs.
- Autorisations : caméra et micro, demandés au moment de s'en servir. Internet.

## 5. Ce qui reste

1. Compte développeur. Personnel et récent : essai fermé avec au moins 12 personnes pendant 14 jours. Entreprise : numéro D-U-N-S.
2. Clé privée : `bash tools/signing_key.sh`, puis les deux secrets GitHub.
3. Trois produits dans la Play Console : `iroluma_premium_monthly`, `iroluma_premium_yearly`, `iroluma_premium_lifetime`, et leurs prix.
4. `site/.well-known/assetlinks.json` : identifiant `com.iroluma.camera` et empreinte donnée par la Play Console, sinon les liens s'ouvrent dans le navigateur.
5. Un achat, une restauration et un abonnement résilié, essayés avec un compte de test. **Jamais fait.**
6. Fiche : textes, captures, image de présentation, et le droit de publier la scène de démonstration.

## Sources
- [Données utilisateur et politique de confidentialité](https://support.google.com/googleplay/android-developer/answer/10144311?hl=en)
- [Formulaire « Sécurité des données »](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en)
- [Paiements](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en)
- [Notes, avis et installations](https://support.google.com/googleplay/android-developer/answer/9898684?hl=en)
- [Mise à jour et code extérieur à Google Play](https://support.google.com/googleplay/android-developer/answer/16559646)
