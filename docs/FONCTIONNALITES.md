# tlprice — inventaire des fonctionnalités

> État au 28 novembre 2026, base de travail pour le refactor.
> 11 écrans · 77 routes d'API · 6 tâches planifiées · 22 entités · ~5 200 lignes de front, ~5 000 lignes de services back.

L'idée centrale : afficher le **vrai solde disponible**.

```text
solde banque + crédits à venir − débits à venir − dépenses pas encore débitées
```

---

## 1. Solde — écran d'accueil (`/`)

- **Solde projeté** à une date choisie : 7 jours, fin de mois, 12 mois ou date libre.
- **Courbe** : passé constaté en trait plein, projection en pointillé, seuil d'alerte en repère.
- **Mouvements** de la période, groupés par jour avec le net de chaque journée.
- **Capacité d'épargne** : combien virer sans passer sous le seuil, calculée sur le creux de la période.
- **Fiabilité des prévisions** : la projection d'il y a 30 jours comparée au solde réellement constaté.
- **Répartition par catégorie** (« Où part l'argent »).
- **Scénario** sélectionnable : solde avec et sans, et écart entre les deux.
- **Synchro bancaire** : tirer pour rafraîchir sur mobile, bouton sur ordinateur.
- **Solde manuel** quand aucune banque n'est connectée.
- Badges : seuil franchi, écarts à contrôler.

API : `GET /api/solde`, `PUT /api/solde`, `GET /api/solde/projete`, `GET /api/solde/capacite-epargne`, `GET /api/historique`, `GET /api/historique/fiabilite`.

## 2. Calendrier (`/calendrier`)

- **Vue mensuelle** : mouvements de chaque jour et solde de fin de journée ; jours négatifs en rouge.
- **Mois civil** ou **cycle de paie** (du 25 au 24).
- **Bilan** de la période : revenus, dépenses, reste.
- **Agenda d'un jour** (feuille du bas) : ajuster ou annuler **une seule échéance** sans toucher à l'opération récurrente.
- Changement de mois par balayage sur mobile.
- Bouton **« Détecter mes abonnements »**.

API : `GET /api/calendrier/{annee}/{mois}`, `POST|DELETE /api/operations/{id}/exceptions`, `POST /api/abonnements/detecter`.

## 3. Récurrent (`/operations`)

- Opérations récurrentes : créer, modifier, activer / désactiver, supprimer.
- Fréquences **hebdomadaire, mensuelle, annuelle** ; jour du mois, date de début et de fin.
- **9 catégories** : logement, alimentation, transport, abonnements, santé, loisirs, revenus, épargne, autre.
- **Impact avant suppression** : ajustements et lignes de contrôle emportés.

API : `GET|POST /api/operations`, `PUT|DELETE /api/operations/{id}`, `GET /api/operations/{id}/impact`, `PATCH /api/operations/{id}/libelle`.

## 4. Ponctuel (`/transactions`)

- Dépenses et rentrées ponctuelles avec l'indicateur **« pas encore débitée »**, cœur de la gestion du décalage de 3 jours de la banque.
- Badges **« Apple Pay »** et **« débitée le … »** (rapprochement automatique).
- **Export CSV / Excel** d'une période, échéances récurrentes incluses ou non.

API : `GET|POST /api/transactions`, `PATCH /api/transactions/{id}/debitee`, `PATCH /api/transactions/{id}/libelle`, `DELETE /api/transactions/{id}`, `GET /api/export`.

## 5. Banque (`/banque`)

- Connexion **DSP2 via Enable Banking** en 4 étapes : créer son application, saisir ses identifiants (clé `.pem` chiffrée en AES-256-GCM), choisir sa banque, autoriser.
- Vérification de l'URL de retour, alerte d'expiration du consentement de 90 jours.

API : `GET /api/banque/statut`, `GET /api/banque/redirect-url`, `POST /api/banque/config`, `GET /api/banque/banques`, `POST /api/banque/choisir`, `GET /api/banque/connexion`, `POST /api/banque/callback`, `POST /api/banque/synchroniser`.

## 6. Import (`/import`)

- Historique bancaire sur 30, 60 ou 90 jours (pagination Enable Banking suivie).
- Par ligne : **+ Abonnement** en un clic, **Récurrent** ou **Ponctuel** via formulaire, **Ignorer**.
- Badge **« abonnement ? »** deviné d'après le nom (Netflix, Free, EDF, assurances, prélèvements SEPA…) et filtre « Abonnements probables ».
- **« Déjà importé »** : doublons avec ce qui est déjà saisi.
- Renommer une ligne **crée une règle** appliquée aux imports suivants.

API : `GET /api/banque/transactions`, `POST /api/regles-renommage`.

## 7. Contrôle (`/controle`)

- Confronte ce que tlprice annonçait à ce que la banque a réellement débité (45 jours).
- Appariement par règles de renommage, sinon par montant et date (marqué « probable »).
- Actions : **corriger cette fois**, **corriger définitivement**, **annuler l'échéance**, **ignorer**.
- Confirmer un rapprochement incertain **crée la règle de renommage** correspondante.

API : `GET /api/rapprochement`, `POST /api/rapprochement/analyser`, `GET /api/rapprochement/en-attente`, `POST /api/rapprochement/{id}/{ponctuel|definitif|annuler-echeance|ignorer}`.

## 8. Scénarios (`/scenarios`, « Et si… »)

- Listes de mouvements **hypothétiques**, jamais persistés comme de vrais mouvements.
- **Simulateur visuel** : courbes sans et avec le scénario, surface entre les deux.

API : `GET|POST /api/scenarios`, `PUT|DELETE /api/scenarios/{id}`.

## 9. Règles (`/regles`)

- Liste et suppression des règles de renommage (motif bancaire → nom + catégorie).
- Utilisées à **4 endroits** : import, contrôle, détection d'abonnements, Apple Pay.

API : `GET /api/regles-renommage`, `DELETE /api/regles-renommage/{id}`.

## 10. Réglages (`/parametres`)

- **Apparence** : thème clair / sombre.
- **Seuil d'alerte**.
- **Solde du compte** (saisie manuelle).
- **Récap e-mail** quotidien à l'heure choisie, avec **SMTP par utilisateur** (préréglages Gmail, Outlook, Yahoo, iCloud) et e-mail de test.
- **Notifications sur le téléphone** (Web Push) : activation, test, **une heure par appareil**, renommer / déconnecter un appareil, option « même si rien aujourd'hui ».
- **Paiements Apple Pay** : clé personnelle (générer / révoquer) et guide du Raccourci iPhone.
- **Sauvegarde et transfert** : export / import JSON complet du compte.
- **Sauvegardes automatiques** : liste, téléchargement, sauvegarde immédiate.
- **Changement de mot de passe** (déconnecte les autres appareils).

API : `GET|PUT /api/parametres`, `GET /api/parametres/alerte`, `GET /api/parametres/mail-disponible`, `POST /api/parametres/test-email`, `GET|PUT|DELETE /api/parametres/smtp`, `/api/push/*` (8 routes), `GET|POST|DELETE /api/raccourci/cle`, `/api/donnees/*` (5 routes), `POST /api/auth/mot-de-passe`.

## 11. Connexion (`/connexion`)

- Connexion et inscription ; **inscriptions fermées par défaut** (seul le tout premier compte est possible).
- **Connexion persistante** de 48 h à 30 jours, qui survit à la fermeture de l'app et aux redéploiements.

API : `GET /api/auth/config`, `POST /api/auth/inscription`, `POST /api/auth/login`, `GET /api/auth/moi`.

---

## Ce qui tourne tout seul

| Quand | Quoi |
|---|---|
| À chaque paiement Apple Pay | `POST /api/raccourci/paiement` : dépense en attente créée, notification « ajouté au calendrier · il te reste X » |
| À chaque synchro (manuelle ou auto) | Solde, rapprochement des dépenses en attente, détection d'abonnements, historique du solde |
| Toutes les heures à la demie | Synchro bancaire avant les envois prévus, contrôle (rapprochement), alerte de consentement |
| Toutes les heures pile | Récap e-mail et push quotidiens, selon l'heure de chaque utilisateur et de chaque appareil |
| Chaque soir à 23h45 | Capture du solde du jour (historique) |
| Chaque nuit à 3h15 | Sauvegarde JSON du compte par l'appli |
| Toutes les 10 min | Purge des compteurs anti-bruteforce |

## Côté iPhone

- **PWA** installable, **hors ligne** (app et dernières données en cache, écritures jamais rejouées), polices embarquées, session expirée gérée.
- Geste **tirer pour rafraîchir**, **notifications** natives, **Raccourci Apple Pay**.

## Sécurité

- Anti-bruteforce : 5 échecs par e-mail ou 20 par IP en 15 minutes déclenchent un blocage.
- CSP stricte, HSTS, CSRF.
- Clés bancaires chiffrées (AES-256-GCM), hash du mot de passe jamais renvoyé, clé Apple Pay stockée sous forme d'empreinte SHA-256.
- Java ne tourne pas en root dans le conteneur.

## Modèle de données (22 entités)

`Utilisateur`, `Parametres`, `Compte`, `HistoriqueSolde`, `OperationRecurrente` (+ `Frequence`, `TypeOperation`, `Categorie`), `ExceptionEcheance`, `Transaction` (table `transaction_ponctuelle`), `Scenario`, `LigneScenario`, `RegleRenommage`, `RapprochementEcheance` (+ `StatutRapprochement`, `ConfianceRapprochement`), `AbonnementDetecte`, `ConfigBancaire`, `ConnexionBancaire`, `EtatAutorisation`, `ConfigSmtp`, `AbonnementPush`, `CleRaccourci`.

## Stack

- **Back** : Spring Boot 3.5, Java 21, Spring Security, JPA, PostgreSQL 16 (H2 en dev et en test), Spring Mail, Actuator, nimbus-jose-jwt (Enable Banking), web-push, Apache POI (Excel).
- **Front** : React 19, Vite 8, TypeScript 5.9, React Router 7, CSS écrit à la main, polices Archivo et IBM Plex Mono. Aucune bibliothèque de composants.
- **Prod** : VPS Ubuntu, Docker Compose, Caddy + Cloudflare, déploiement automatique après CI verte.

---

## Points à traiter dans le refactor

1. **Navigation** : 10 onglets (4 principaux, 6 secondaires). Import, Contrôle, Règles et Banque traitent tous de « ce que dit la banque » et pourraient former un seul espace.
2. **Trois rapprochements qui se recoupent** : le Contrôle (échéances face à la banque), le rapprochement Apple Pay (ponctuelles face à la banque) et le « déjà importé » de l'Import. Chacun a sa propre logique d'appariement ; un moteur unique simplifierait beaucoup.
3. **Sauvegardes en double** : celles de l'appli (JSON nocturne, pensé pour la carte SD du Pi) doublonnent celles du VPS (base complète, copie sur PC et cloud chiffré). L'export JSON n'inclut pas les nouveautés : origine Apple Pay, date de débit, clé du Raccourci, abonnements détectés.
4. **Services fourre-tout** : `EnableBankingService` (544 lignes) mélange autorisation, transactions, solde et dédoublonnage ; `NotificationService` (462 lignes) gère à la fois l'e-mail et le push.
5. **Pas de migrations de base** : le schéma évolue avec `ddl-auto=update` (Flyway est sur la feuille de route).
6. **Un seul compte bancaire** : le multi-comptes (courant, livret, joint) est sur la feuille de route et touche tout le modèle.
7. **Front** : grosses pages (Réglages 577 lignes, Import 508), types en double (`Transaction` dans `api.ts` et dans `Transactions.tsx`), aucun test front hors build.
8. **Restes du Raspberry Pi** : `scripts/installer-pi.sh`, `docs/INSTALLATION-PI.md`, commentaires sur la carte SD et le Pi 3B+ un peu partout.
