# 📨 Estafette

[English](README.md) · **Français**

Estafette est un outil libre et générique pour préparer et valider les publications Facebook d'une association. Il est configurable pour n'importe quelle organisation : voir [Configurer votre organisation](#configurer-votre-organisation).

- un **collaborateur** rédige une publication dans un éditeur riche (gras, italique, listes, liens, emojis) avec **jusqu'à 10 images**, voit un aperçu « carte Facebook » en direct et l'**envoie pour validation** ;
- un **administrateur** relit, puis **valide et publie** sur la page Facebook de l'association, ou **renvoie la publication** à son auteur avec un commentaire ;
- une publication peut être **programmée** à une date et une heure données : l'auteur indique une date souhaitée, l'administrateur la confirme ou la change.

| Rédaction, avec l'aperçu Facebook en direct | Relecture par un administrateur |
|---|---|
| ![Éditeur](screenshots/02-editeur.png) | ![Relecture](screenshots/04-relecture.png) |
| **Publications à valider et programmées** | **Publication renvoyée avec un commentaire** |
| ![À valider](screenshots/03-a-valider.png) | ![Renvoyée](screenshots/05-renvoyee.png) |

<details>
<summary>Autres captures : liste, publication publiée, utilisateurs, mobile</summary>

![Liste des publications](screenshots/06-liste.png)
![Publication publiée](screenshots/07-publiee.png)
![Utilisateurs](screenshots/08-utilisateurs.png)
<img src="screenshots/09-mobile-editeur.png" alt="Éditeur sur mobile" width="300"> <img src="screenshots/10-mobile-relecture.png" alt="Relecture sur mobile" width="300">
</details>

Les captures montrent une association fictive, « Les Rayons Verts », en mode simulation (aucune page Facebook connectée).

```mermaid
stateDiagram-v2
    direction LR
    state "Brouillon" as DRAFT
    state "En attente" as SUBMITTED
    state "À retravailler" as REJECTED
    state "Programmée" as SCHEDULED
    state "Publiée" as PUBLISHED
    state "Échec" as FAILED

    [*] --> DRAFT
    DRAFT --> SUBMITTED: envoyer
    SUBMITTED --> REJECTED: renvoyer au rédacteur (commentaire)
    REJECTED --> SUBMITTED: envoyer à nouveau
    SUBMITTED --> PUBLISHED: valider
    SUBMITTED --> SCHEDULED: programmer
    SCHEDULED --> SUBMITTED: annuler
    SCHEDULED --> PUBLISHED: heure atteinte
    SUBMITTED --> FAILED: erreur Facebook
    SCHEDULED --> FAILED: erreur Facebook / trop tard
    FAILED --> PUBLISHED: publier
    FAILED --> SCHEDULED: reprogrammer
    FAILED --> REJECTED: renvoyer au rédacteur
    PUBLISHED --> [*]
```

## Images

- On peut joindre **jusqu'à 10 images** par publication (`app.max-images`). Formats acceptés : JPEG, PNG, GIF. Taille : 10 Mo par image, 60 Mo par envoi.
- Dans l'éditeur, chaque image existante peut être **retirée** ou placée **en premier**. Cette première image est la plus grande dans la mosaïque Facebook. Une nouvelle image s'enlève avant l'enregistrement avec ✕.
- L'aperçu reproduit la mosaïque de Facebook : 1 à 5 vignettes, et « +N » sur la dernière s'il y en a plus.
- Côté Facebook :
  - **une image** : une seule photo publiée avec le texte (`/photos`) ;
  - **plusieurs images** : chaque photo est d'abord envoyée sans être publiée (`published=false`), puis une seule publication les regroupe (`/feed` + `attached_media`).
- Si l'envoi d'une photo échoue, rien n'est publié : la publication passe en « Échec » et l'administrateur peut réessayer. Les photos déjà envoyées restent invisibles sur Facebook.
- Les publications créées avant cette version, avec une seule image, sont reprises automatiquement au démarrage.

## Programmation

- Dans l'éditeur, le champ **Date de publication souhaitée** est facultatif. Vide, la publication part dès sa validation.
- Sur la page de la publication, l'administrateur choisit **Valider et publier maintenant** ou **Valider et programmer**. Le champ de date est pré-rempli avec le souhait de l'auteur.
- La page **À valider** liste aussi les publications programmées. On peut **annuler** une programmation : la publication revient « en attente » et peut être reprogrammée.
- Les dates sont saisies et affichées dans le fuseau `app.timezone` (par défaut `Europe/Paris`).

**L'application doit tourner à l'heure prévue.** C'est elle qui publie : un planificateur vérifie chaque minute les publications arrivées à échéance. Elle ne se sert pas de la programmation native de Facebook. On peut ainsi annuler ou modifier une publication programmée sans passer par Facebook, et le mode simulation fonctionne aussi.
Si l'application était arrêtée :
- au redémarrage, elle publie ce qui aurait dû partir, à condition que le retard ne dépasse pas `app.scheduler.max-delay` (2 h par défaut) ;
- au-delà, la publication **n'est pas envoyée**, car l'information est peut-être périmée (événement passé…). Elle passe en « Échec de publication » avec un message, et l'administrateur choisit de la publier ou de la reprogrammer.

Hébergez donc l'application sur une machine allumée en permanence (petit VPS, Raspberry Pi…), pas sur un ordinateur portable.

Le planificateur garde en mémoire l'heure de la prochaine publication programmée : il n'interroge la base qu'à cette heure-là, après une programmation, et une fois par jour. Une base « serverless » (Koyeb, Neon…) peut ainsi se mettre en veille quand personne n'utilise Estafette.

## Mentionner des pages (« @ »)

- Les administrateurs tiennent un **carnet de pages** (menu Facebook → *carnet de pages*, ou `/admin/pages`) : nom affiché, adresse Facebook et, facultatif, identifiant numérique de la page.
- Dans l'éditeur, taper **`@` puis le début d'un nom** propose les pages du carnet. La recherche ignore les accents et les majuscules. On choisit avec les flèches et Entrée (ou Tab), ou à la souris. La mention s'insère comme un bloc, qui se supprime d'un coup.
- **Facebook réserve les vrais tags** (nom cliquable, page prévenue) aux applications validées par Meta : il faut la fonctionnalité *Page Mentioning*, avec App Review et vérification de l'entreprise. Sans elle, Estafette publie **le nom en clair**. La page de la publication liste alors les pages mentionnées, avec un lien vers chacune, et explique comment les taguer à la main sur Facebook (⋯ → *Modifier la publication*).
- Si Meta accorde un jour la fonctionnalité, définissez `FACEBOOK_PAGE_MENTIONING=true`. Les pages dont l'identifiant est renseigné partent alors en vrai tag (`@[identifiant]`). Ne l'activez pas avant : Facebook supprimerait le tag et le nom disparaîtrait du texte.

## Notifications par e-mail

Les **administrateurs actifs qui ont une adresse e-mail** reçoivent un e-mail dans deux cas :
- une publication est **envoyée pour validation**. L'e-mail contient l'auteur, le titre, la date souhaitée, le nombre d'images, le texte tel qu'il partira sur Facebook et un lien direct vers la page de relecture ;
- une **publication programmée n'a pas pu partir**, parce que Facebook l'a refusée ou que l'heure était trop dépassée. L'e-mail donne la raison et un lien pour la publier ou la reprogrammer.

Les adresses se gèrent dans **Utilisateurs** : à la création d'un compte, ou ensuite dans la colonne *E-mail*. Une 🔔 signale les administrateurs qui reçoivent les notifications. Pour ne plus en recevoir, il suffit d'effacer son adresse. Les collaborateurs ne reçoivent rien.

**Configurer l'envoi** dans `config/application.yml`. Le serveur SMTP est celui de votre hébergeur ou de votre messagerie : OVH, Gandi, Gmail avec un mot de passe d'application, etc.

```yaml
spring:
  mail:
    host: smtp.exemple.org
    port: 587
    username: estafette@exemple.org
    password: ${ESTAFETTE_SMTP_PASSWORD:}   # par variable d'environnement
    properties.mail.smtp.auth: true
    properties.mail.smtp.starttls.enable: true
estafette:
  mail:
    from: "Estafette – Mon association <estafette@exemple.org>"
    app-url: https://estafette.exemple.org   # adresse publique, pour les liens
```

- **Sans `spring.mail.host` :** les e-mails sont seulement écrits dans les logs, et la page *Utilisateurs* le signale.
- **Envoi en arrière-plan :** un serveur SMTP lent ou en panne ne bloque jamais l'envoi pour validation. L'échec est noté dans les logs.

## Démarrer

Prérequis : JDK 21 ou plus récent.

```bash
./mvnw spring-boot:run          # Windows : mvnw.cmd spring-boot:run
```

Ouvrir http://localhost:8080 et se connecter avec `admin` / `changeme`. Ce compte est créé au premier démarrage : **changez son mot de passe** dans *Mon compte* (👤 dans le menu). Créez ensuite les comptes des collaborateurs depuis *Utilisateurs*.

Dans **Mon compte**, chaque utilisateur peut changer lui-même son mot de passe (il doit confirmer l'ancien) et son adresse e-mail. L'administrateur peut toujours réinitialiser le mot de passe de quelqu'un depuis *Utilisateurs*, par exemple en cas d'oubli.

Sans configuration Facebook, l'application tourne en **mode simulation** : un bandeau l'indique, et le texte « publié » apparaît seulement dans les logs.

Les données (base H2 et images) sont stockées dans `./data`. **Sauvegardez ce dossier**, ainsi que `config/` (votre configuration et la clé de chiffrement `config/secret.key`), de préférence **séparément**.

## Base de données

Par défaut, Estafette utilise **H2**, une base embarquée qui tient dans un fichier (`data/estafette.mv.db`). Il n'y a rien à installer.

Elle fonctionne aussi avec **MariaDB** ou MySQL. Le pilote est inclus, et le scénario complet a été testé sur MariaDB 11.4. Dans `config/application.yml` :

```yaml
spring:
  datasource:
    url: jdbc:mariadb://serveur:3306/estafette
    username: estafette
    password: ${ESTAFETTE_DB_PASSWORD:}
```

1. **La base doit être en `utf8mb4`.** Sinon, les emojis et le gras Unicode (𝗴𝗿𝗮𝘀) ne s'enregistrent pas. Pour le vérifier, puis le corriger si besoin, **avant** le premier démarrage :
   ```sql
   SELECT default_character_set_name FROM information_schema.schemata WHERE schema_name = 'estafette';
   ALTER DATABASE estafette CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
2. **Droits de l'utilisateur :** Estafette crée et met à jour ses tables au démarrage. Il lui faut donc `CREATE, ALTER, INDEX, REFERENCES, SELECT, INSERT, UPDATE, DELETE` sur `estafette.*`.
3. **Les dates sont enregistrées en UTC.** L'affichage se fait dans `app.timezone`.
4. **Les images sont stockées dans la base** (`LONGBLOB`), voir « Stockage des images ». Il faut que `max_allowed_packet` soit d'au moins 16 Mo, ce qui est la valeur par défaut de MariaDB.
5. **Les données ne sont pas recopiées automatiquement depuis H2.** Au premier démarrage sur MariaDB, Estafette recrée le compte `admin` / `changeme`. Pour garder vos données, voir « Copier les données d'une base à une autre ».
6. **Sécurité :** n'exposez pas le port 3306 à tout Internet. Le mieux est qu'Estafette tourne sur le même serveur et se connecte via `localhost`. Sinon, limitez l'accès par pare-feu à l'adresse du serveur d'Estafette, et activez TLS (`?sslMode=verify-full`).

### PostgreSQL

Estafette fonctionne aussi avec **PostgreSQL**. Le pilote est inclus, et le scénario complet a été testé sur PostgreSQL 17 et 18. Le profil `postgres` lit la base dans des variables d'environnement :

```
SPRING_PROFILES_ACTIVE=postgres
ESTAFETTE_POSTGRES_HOST=…      ESTAFETTE_POSTGRES_PORT=5432
ESTAFETTE_POSTGRES_DATABASE=…  ESTAFETTE_POSTGRES_USERNAME=…  ESTAFETTE_POSTGRES_PASSWORD=…
```

Le texte des publications est stocké en `text` et les images en `bytea`, sans « large objects ».

Attention : un `spring.datasource.*` placé dans `config/application.yml` est prioritaire sur le profil. Retirez-le, ou commentez-le, si vous utilisez le profil.

Dans le cloud, les variables `DB_*` sont plus simples : voir « Déploiement dans le cloud ».

### Neon (Lakebase Postgres), facultatif

Le **profil `neon`** lit la chaîne de connexion fournie par Neon :

```
SPRING_PROFILES_ACTIVE=neon  ./mvnw spring-boot:run        # PowerShell : $env:SPRING_PROFILES_ACTIVE="neon"
```

Pour en faire la base par défaut d'une installation, mettez `spring.profiles.active: neon` dans `config/application.yml`.

- Le profil lit `DATABASE_URL` dans l'environnement, ou à défaut dans `.env.local` ou `.env` (tels qu'écrits par `neon env pull`), et la traduit en configuration JDBC (SSL obligatoire, avec vérification du certificat : `verify-full`). Il **passe devant** `config/application.yml`.
- L'application utilise la **connexion poolée** (`DATABASE_URL`), comme le recommande Neon. Pour une opération lourde comme la copie de base, ajoutez `--estafette.neon.direct=true` pour passer par la connexion directe (`DATABASE_URL_UNPOOLED`).
- Pour tester sans toucher à la production, créez une branche Neon : c'est une copie instantanée, qui peut expirer automatiquement.
- **Mise en veille de Neon** : le planificateur n'interroge la base qu'aux échéances (voir « Programmation »), et `/ping` ne la touche pas. Neon peut donc s'endormir quand personne n'utilise Estafette. Surveillez quand même la consommation de calcul (CU-hours) sur l'offre gratuite.

### Copier les données d'une base à une autre

Pour changer de base (H2 → MariaDB, MariaDB → PostgreSQL…) sans rien perdre, lancez Estafette **une fois** sur la **nouvelle** base, avec l'adresse de l'**ancienne** :

```
java -jar estafette.jar --server.port=0 --estafette.copy-from.url=jdbc:mariadb://ancien-serveur:3306/estafette --estafette.copy-from.username=estafette --estafette.copy-from.password=…
```

- L'outil crée les tables de la nouvelle base, puis recopie les utilisateurs (avec leurs mots de passe), les publications, les images, le carnet de pages et la connexion Facebook. Il conserve les numéros et recale les compteurs, puis **s'arrête**. Ensuite, redémarrez Estafette normalement.
- Tout se fait en **une seule transaction** : en cas d'erreur, la nouvelle base reste inchangée. Le planificateur est désactivé pendant la copie, pour qu'aucune publication ne parte.
- Si la nouvelle base contient déjà des données, la copie est refusée. Ajoutez `--estafette.copy-from.overwrite=true` pour les remplacer.
- **La clé de chiffrement doit être la même** que celle de l'ancienne installation : `ESTAFETTE_SECRET_KEY` doit contenir le contenu de `config/secret.key`. Sinon, le jeton Facebook copié sera illisible (la copie le signale) et il faudra reconnecter la page.
- Les dates sont converties correctement, quel que soit le fuseau des deux bases.

## Stockage des images

Par défaut (`estafette.images.storage=database`), les images sont **dans la base de données** :
- **Aucun fichier sur le disque de l'application :** on peut la déployer dans un conteneur ou dans le cloud, la redéployer, ou la déplacer sans rien perdre.
- **Une seule chose à sauvegarder :** la base.
- **Les images d'une version précédente**, encore dans `app.upload-dir` (`data/uploads`), sont **importées automatiquement** au démarrage. Le log l'indique, et ce dossier peut ensuite être supprimé.

Pour garder les images sur le disque, réglez `estafette.images.storage: file`. Elles vont alors dans `app.upload-dir`.

Les images sont servies avec un cache navigateur de 30 jours. C'est sans risque : le nom d'une image est unique et son contenu ne change jamais.

## Déploiement dans le cloud (Koyeb, conteneur…)

`config/application.yml` reste sur votre poste : dans le cloud, **tout passe par des variables d'environnement**.

Sans `DB_HOST`, par exemple sur un poste de développement, Estafette utilise sa base H2 locale (`data/`).

Le `Dockerfile` construit lui-même le jar (deux étapes : Maven, puis une image JRE) : `docker build -t estafette .` suffit. Le workflow GitHub « Docker » publie l'image sur Docker Hub à la demande (Actions → Docker → Run workflow, tag `latest`) ou quand on pousse un tag `v1.2.3` ; il lui faut la variable de dépôt `DOCKERHUB_IMAGE` (par exemple `moncompte/estafette`) et les secrets `DOCKERHUB_USERNAME` et `DOCKERHUB_TOKEN`. Lancé sur `main`, il redéploie ensuite le service Koyeb (décochez « deploy » pour l'éviter) ; il lui faut alors la variable `KOYEB_SERVICE` (`<app>/<service>`) et le secret `KOYEB_API_TOKEN` (console Koyeb → Settings → API).

| Variable | Valeur | Pourquoi |
|---|---|---|
| `DB_HOST`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` (secret) | fournis par la base PostgreSQL de l'hébergeur | **activent PostgreSQL** (SSL obligatoire, certificat du serveur vérifié). Facultatifs : `DB_PORT`, `DB_SSLMODE` (`verify-full` par défaut ; `require` pour une base au certificat auto-signé : chiffré, mais sans vérification) |
| `PORT` | fourni par l'hébergeur | port d'écoute (8080 par défaut) |
| `ESTAFETTE_SECRET_KEY` | contenu de `config/secret.key` | **indispensable** : sinon, une clé est régénérée à chaque redéploiement et le jeton Facebook devient illisible |
| `ESTAFETTE_ADMIN_PASSWORD` | un vrai mot de passe | mot de passe du compte `admin` créé sur une base vide (sinon `changeme`) |
| `ESTAFETTE_ORG_NAME`, `ESTAFETTE_ORG_URL`, `ESTAFETTE_ORG_LOGO_URL` | `Mon association`, … | nom affiché |
| `ESTAFETTE_APP_URL` | l'adresse publique (`https://…`) | liens dans les e-mails |
| `FACEBOOK_APP_ID`, `FACEBOOK_APP_SECRET` (secret), `FACEBOOK_LOGIN_CONFIG_ID` (facultatif) | app Meta | bouton « Se connecter avec Facebook » |
| `FACEBOOK_PAGE_MENTIONING` | `false` (par défaut) | `true` seulement si Meta a accordé *Page Mentioning* à l'app |
| `FACEBOOK_PAGE_NAME` (facultatif), `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | … | e-mails |

- **Une seule instance.** Le planificateur et la protection contre les doubles publications supposent une instance unique : ne la multipliez pas.
- **Pas de mise en veille.** L'instance doit tourner en permanence, sinon les publications programmées ne partent pas pendant qu'elle dort. L'instance gratuite de Koyeb s'endort après 1 h sans requête HTTP : le travail du planificateur ne compte pas. Créez donc un ping externe gratuit, par exemple sur [cron-job.org](https://cron-job.org), qui appelle `https://<votre-adresse>/ping` toutes les 30 minutes. `/ping` répond `ok` sans connexion, sans cookie et **sans requête en base**, et la base « serverless » peut donc toujours se mettre en veille. Si l'instance dort malgré tout, une publication programmée part au réveil si son retard ne dépasse pas 2 h ; au-delà, elle passe en échec et les administrateurs reçoivent un e-mail.
- **Derrière le proxy HTTPS**, Estafette s'appuie sur les en-têtes `X-Forwarded-*` (`server.forward-headers-strategy=native`) : cookie de session `Secure`, HSTS.

## Configurer votre organisation

Le code ne contient rien de propre à une association. Chaque installation a son fichier **`config/application.yml`** :
- il est à la racine du projet, et Spring Boot le charge automatiquement ;
- il est ignoré par git ;
- il est lu en UTF-8, vous pouvez donc y écrire des accents.

Pour le créer, copiez `config/application.yml.exemple` :

```yaml
estafette:
  organization:
    name: Mon association
    url: https://exemple.org
    logo-url: https://…/logo.png   # facultatif, carré
facebook:
  page-id: ${FACEBOOK_PAGE_ID:}
  page-access-token: ${FACEBOOK_PAGE_TOKEN:}
```

Le nom de l'organisation s'affiche dans l'en-tête et sur la page de connexion. C'est aussi le nom de page utilisé dans l'aperçu Facebook, sauf si `facebook.page-name` est renseigné.

On peut aussi tout passer par variables d'environnement : `ESTAFETTE_ORG_NAME`, `ESTAFETTE_ORG_URL`, `ESTAFETTE_ORG_LOGO_URL`.

Ne mettez pas d'accents dans `src/main/resources/application.properties` : Spring Boot lit les fichiers `.properties` en ISO-8859-1.

## Facebook n'affiche pas le texte riche

Une publication Facebook ne contient que du **texte brut**, sans HTML ni Markdown. L'éditeur ne propose donc que ce qui peut être converti, côté serveur, au moment de publier (`FacebookTextConverter`) :

| Éditeur           | Sur Facebook                                         |
|-------------------|------------------------------------------------------|
| **gras**, *italique* | caractères Unicode 𝗴𝗿𝗮𝘀 / 𝘪𝘵𝘢𝘭𝘪𝘲𝘶𝘦                  |
| liste à puces / numérotée | `• ` / `1. `                                 |
| lien              | `texte (https://…)` (Facebook rend l'URL cliquable)  |
| paragraphes, emojis | conservés                                          |

L'aperçu affiché à côté de l'éditeur et sur la page de validation est **exactement** le texte envoyé. L'administrateur valide donc ce qui sera réellement publié.

> ⚠️ Le gras et l'italique Unicode sont mal lus par les lecteurs d'écran, et la recherche Facebook les ignore. Utilisez-les avec parcimonie (titre, mot-clé).

## Connecter la page Facebook

### Le bouton « Se connecter avec Facebook » (recommandé)

C'est le plus simple, mais il demande qu'Estafette soit accessible en **HTTPS** par une adresse publique.
1. Dans l'app Meta, allez dans **Facebook Login for Business → Paramètres → URI de redirection OAuth valides** et ajoutez l'adresse de retour affichée sur la page *Facebook* d'Estafette, du type `https://votre-adresse/admin/facebook/oauth/callback`.
2. Définissez `FACEBOOK_APP_ID` et `FACEBOOK_APP_SECRET`, tous deux dans *Paramètres de l'app → Général*. Si votre app utilise Facebook Login for Business, ajoutez aussi `FACEBOOK_LOGIN_CONFIG_ID` : créez une configuration dans *Facebook Login for Business → Configurations*, avec un jeton d'accès utilisateur et les permissions `pages_show_list`, `pages_read_engagement` et `pages_manage_posts`. Sans cette variable, Estafette demande ces permissions directement.
3. Redémarrez, puis cliquez sur **Se connecter avec Facebook** dans le menu *Facebook*. Facebook demande d'autoriser l'app et de cocher la page, puis vous ramène dans Estafette pour la choisir.

La clé secrète reste dans les variables d'environnement, jamais en base. Le retour de Facebook est protégé par un paramètre `state` aléatoire, propre à chaque tentative.

La méthode manuelle ci-dessous reste disponible en secours.

### Méthode manuelle (Explorateur de la Graph API)

Passez par le menu **Facebook** (administrateurs). L'assistant y est expliqué pas à pas :

1. **Une seule fois :** créer une app Meta sur https://developers.facebook.com/apps/creation/ et choisir le cas d'utilisation *Manage everything on your Page* (« Tout gérer sur votre Page »). À défaut, choisir *Autre*, puis le type *Entreprise*.
2. Dans l'[Explorateur de la Graph API](https://developers.facebook.com/tools/explorer/), générer un jeton avec les permissions `pages_show_list`, `pages_read_engagement` et `pages_manage_posts`. Bien **cocher la page** au moment de valider.
3. Coller l'ID de l'app, sa clé secrète et ce jeton dans Estafette, puis cliquer sur **Rechercher mes pages**.
4. Choisir la page. Estafette fait elle-même l'échange contre un jeton longue durée, puis récupère un jeton de Page **sans expiration**. Elle vérifie que ce jeton fonctionne, puis l'enregistre.

Points à connaître :
- La **clé secrète** sert seulement à l'échange : elle n'est jamais enregistrée. Aucun jeton n'est envoyé au navigateur ni écrit dans les logs.
- Le jeton de Page est enregistré **chiffré** dans la base (AES-256-GCM). La clé vient de la variable `ESTAFETTE_SECRET_KEY` (16 caractères minimum) ou, à défaut, du fichier `config/secret.key`, généré au premier démarrage. Ce fichier est à part de `data/` : une copie de la base seule ne permet pas de publier sur la page. **Sauvegardez cette clé** à part. Si elle est perdue ou changée, la page *Facebook* le signale, les publications échouent avec un message clair, et il suffit de reconnecter la page.
- Un jeton enregistré en clair par une version précédente est chiffré automatiquement au démarrage.
- Le bouton **Tester la connexion** vérifie que la page est toujours accessible.
- Le jeton cesse de fonctionner si vous changez votre mot de passe Facebook, perdez votre rôle sur la page ou supprimez l'app. Il faut alors refaire la connexion.
- **Passez l'app Meta en mode *Live*.** En mode *développement*, l'app peut publier, mais **seules les personnes ayant un rôle sur l'app voient les publications** : le public ne les voit pas, ou les voit sans les images. Pour passer en Live, Meta demande une URL de politique de confidentialité, une URL d'instructions de suppression des données, une icône et une catégorie (*Paramètres de l'app → Général*). Les publications faites en mode développement deviennent alors visibles de tous. Pour publier sur une page que l'on gère, avec un jeton d'administrateur de l'app, l'accès standard suffit en principe, sans validation par Meta. Vérifiez dans une fenêtre de navigation privée.

**Autre possibilité : la configuration.** On peut aussi fixer la page dans `config/application.yml`, ou par variables d'environnement. Une page connectée depuis l'interface est **prioritaire** sur la configuration.

| Variable               | Rôle                                        |
|------------------------|---------------------------------------------|
| `FACEBOOK_PAGE_ID`     | identifiant numérique de la page            |
| `FACEBOOK_PAGE_TOKEN`  | jeton d'accès **de Page**                   |
| `FACEBOOK_PAGE_NAME`   | nom affiché dans l'aperçu                   |
| `FACEBOOK_GRAPH_VERSION` | version de la Graph API (par défaut `v23.0`, à vérifier dans le [changelog](https://developers.facebook.com/docs/graph-api/changelog)) |
| `ESTAFETTE_ADMIN_USER` / `ESTAFETTE_ADMIN_PASSWORD` | premier administrateur |

Appels utilisés (`GraphApiClient`) :
- échange du jeton : `GET /oauth/access_token`, puis liste des pages : `GET /me/accounts` ;
- texte seul : `POST /{page-id}/feed` avec `message` ;
- une image : `POST /{page-id}/photos` avec `source` (fichier) et `caption` ;
- plusieurs images : `POST /{page-id}/photos` avec `published=false` pour chacune, puis `POST /{page-id}/feed` avec `attached_media[i]={"media_fbid":"…"}`.

Si Facebook renvoie une erreur (jeton expiré, permission manquante…), la publication passe en **Échec de publication**. Le message d'erreur est affiché et l'administrateur peut **réessayer** sans refaire la validation.

## Organisation du code

| Dossier / classe | Contenu |
|---|---|
| `OrganizationProperties` | nom, site, logo de l'organisation (estafette.organization.*) |
| `user/` | comptes, rôles (COLLABORATOR, ADMIN), Spring Security (formulaire de connexion) |
| `post/` | entité Post, workflow (PostService), planificateur (PublishScheduler) |
| `image/` | stockage des images : en base (DatabaseImageStorage, défaut) ou sur disque (FileImageStorage) |
| `text/` | nettoyage du HTML (jsoup) et conversion HTML → texte Facebook |
| `facebook/` | GraphApiClient (Graph API), FacebookSettings (page en vigueur), RoutingFacebookPublisher (réel ou simulation) |
| `mention/` | carnet de pages pour les mentions « @ » |
| `mail/` | AdminNotifier : notifications par e-mail des administrateurs |
| `migration/` | DatabaseCopy : copie des données d'une base à une autre |
| `web/` | contrôleurs Thymeleaf, /ping |
| `templates/` | pages (Pico CSS + éditeur Quill, chargés depuis jsDelivr) |

Tests : `./mvnw test`. Ils couvrent la conversion de texte, le workflow complet, les droits, la reprise après une erreur Facebook et la programmation (publication à l'heure, une seule fois, retard trop important, annulation).

## Pistes d'évolution

- Prévenir aussi l'auteur par e-mail quand sa publication est publiée ou renvoyée pour correction.
- Traduire l'interface.

## Licence

Estafette est distribué sous la [licence Apache 2.0](LICENSE).
