# 📨 Estafette

**English** · [Français](README.fr.md)

Estafette is a free, generic tool for drafting, reviewing and publishing a non-profit's Facebook posts. It works for any organization: see [Configure your organization](#configure-your-organization).

> The user interface is in French only for now.

- a **contributor** writes a post in a rich-text editor (bold, italic, lists, links, emojis) with **up to 10 images**, sees a live "Facebook card" preview, and **submits it for review**;
- an **administrator** reviews it, then **approves and publishes** it to the organization's Facebook Page, or **sends it back** to its author with a comment;
- a post can be **scheduled** for a given date and time: the author suggests a date, and the administrator confirms or changes it.

| Writing, with the live Facebook preview | Review by an administrator |
|---|---|
| ![Editor](screenshots/02-editeur.png) | ![Review](screenshots/04-relecture.png) |
| **Posts awaiting review, and scheduled posts** | **Post sent back with a comment** |
| ![Awaiting review](screenshots/03-a-valider.png) | ![Sent back](screenshots/05-renvoyee.png) |

<details>
<summary>More screenshots: list, published post, users, mobile</summary>

![Post list](screenshots/06-liste.png)
![Published post](screenshots/07-publiee.png)
![Users](screenshots/08-utilisateurs.png)
<img src="screenshots/09-mobile-editeur.png" alt="Editor on mobile" width="300"> <img src="screenshots/10-mobile-relecture.png" alt="Review on mobile" width="300">
</details>

The screenshots show a fictional organization, "Les Rayons Verts", in simulation mode (no Facebook Page connected).

```mermaid
stateDiagram-v2
    direction LR
    state "Draft" as DRAFT
    state "Awaiting review" as SUBMITTED
    state "To rework" as REJECTED
    state "Scheduled" as SCHEDULED
    state "Published" as PUBLISHED
    state "Publication failed" as FAILED

    [*] --> DRAFT
    DRAFT --> SUBMITTED: submit
    SUBMITTED --> REJECTED: send back to author (comment)
    REJECTED --> SUBMITTED: submit again
    SUBMITTED --> PUBLISHED: approve
    SUBMITTED --> SCHEDULED: schedule
    SCHEDULED --> SUBMITTED: cancel
    SCHEDULED --> PUBLISHED: time reached
    SUBMITTED --> FAILED: Facebook error
    SCHEDULED --> FAILED: Facebook error / too late
    FAILED --> PUBLISHED: publish
    FAILED --> SCHEDULED: reschedule
    FAILED --> REJECTED: send back to author
    PUBLISHED --> [*]
```

## Images

- Up to **10 images** per post (`app.max-images`). Accepted formats: JPEG, PNG, GIF. Size limits: 10 MB per image, 60 MB per upload.
- In the editor, each existing image can be **removed** or moved **first**. The first image is the largest one in the Facebook mosaic. A newly added image can be dropped with ✕ before saving.
- The preview mimics Facebook's mosaic: 1 to 5 tiles, with "+N" on the last one if there are more.
- On the Facebook side:
  - **one image**: a single photo published with the text (`/photos`);
  - **several images**: each photo is first uploaded unpublished (`published=false`), then a single post groups them (`/feed` + `attached_media`).
- If a photo upload fails, nothing is published: the post goes to "Failed" and the administrator can retry. Photos already uploaded stay invisible on Facebook.
- Posts created by earlier versions, with a single image, are migrated automatically at startup.

## Scheduling

- In the editor, the **Desired publication date** field is optional. When empty, the post goes out as soon as it is approved.
- On the post's page, the administrator chooses **Approve and publish now** or **Approve and schedule**. The date field is pre-filled with the author's wish.
- The **Awaiting review** page also lists scheduled posts. A schedule can be **cancelled**: the post goes back to "awaiting review" and can be rescheduled.
- Dates are entered and displayed in the `app.timezone` time zone (`Europe/Paris` by default).

**The application must be running at the scheduled time.** It publishes by itself: a scheduler checks every minute for posts that are due. It does not use Facebook's native scheduling. A scheduled post can therefore be cancelled or changed without going through Facebook, and simulation mode works too.
If the application was stopped:
- on restart, it publishes what should have gone out, as long as the delay does not exceed `app.scheduler.max-delay` (2 h by default);
- beyond that, the post **is not sent**, because the information may be stale (event already over…). It goes to "Publication failed" with a message, and the administrator decides whether to publish or reschedule it.

So host the application on a machine that is always on (small VPS, Raspberry Pi…), not on a laptop.

The scheduler keeps the time of the next scheduled post in memory: it only queries the database at that time, after a post is scheduled, and once a day. A "serverless" database (Koyeb, Neon…) can therefore scale to zero when nobody is using Estafette.

## Mentioning Pages ("@")

- Administrators maintain a **Page directory** (Facebook menu → *carnet de pages*, or `/admin/pages`): display name, Facebook address and, optionally, the Page's numeric ID.
- In the editor, typing **`@` followed by the start of a name** suggests Pages from the directory. The search ignores accents and case. Pick one with the arrow keys and Enter (or Tab), or with the mouse. The mention is inserted as a single block that is deleted in one go.
- **Facebook reserves real tags** (clickable name, Page notified) for apps approved by Meta: they require the *Page Mentioning* feature, with App Review and Business Verification. Without it, Estafette publishes **the plain name**. The post's page then lists the mentioned Pages, with a link to each, and explains how to tag them by hand on Facebook (⋯ → *Edit post*).
- If Meta ever grants the feature, set `FACEBOOK_PAGE_MENTIONING=true`. Pages with a numeric ID are then published as real tags (`@[id]`). Do not enable it before: Facebook would strip the tag and the name would disappear from the text.

## Email notifications

**Active administrators with an email address** receive an email in two cases:
- a post is **submitted for review**. The email contains the author, the title, the desired date, the number of images, the text exactly as it will appear on Facebook, and a direct link to the review page;
- a **scheduled post could not go out**, because Facebook rejected it or it was too late. The email gives the reason and a link to publish or reschedule it.

Addresses are managed in **Utilisateurs** (Users): when creating an account, or later in the *E-mail* column. A 🔔 marks the administrators who receive notifications. To stop receiving them, just clear your address. Contributors receive nothing.

**Configure sending** in `config/application.yml`. Use the SMTP server of your host or mail provider: OVH, Gandi, Gmail with an app password, etc.

```yaml
spring:
  mail:
    host: smtp.example.org
    port: 587
    username: estafette@example.org
    password: ${ESTAFETTE_SMTP_PASSWORD:}   # from an environment variable
    properties.mail.smtp.auth: true
    properties.mail.smtp.starttls.enable: true
estafette:
  mail:
    from: "Estafette – My organization <estafette@example.org>"
    app-url: https://estafette.example.org   # public address, for links
```

- **Without `spring.mail.host`:** emails are only written to the logs, and the *Utilisateurs* page says so.
- **Sent in the background:** a slow or broken SMTP server never blocks submitting a post. Failures are logged.

## Getting started

Requirement: JDK 21 or later.

```bash
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run
```

Open http://localhost:8080 and log in with `admin` / `changeme`. This account is created on first startup: **change its password** in *Mon compte* (My account, 👤 in the menu). Then create the contributors' accounts from *Utilisateurs*.

In **Mon compte**, every user can change their own password (confirming the old one) and their email address. An administrator can always reset someone's password from *Utilisateurs*, for instance if they forgot it.

Without Facebook configuration, the application runs in **simulation mode**: a banner says so, and the "published" text only appears in the logs.

Data (H2 database and images) is stored in `./data`. **Back up this folder**, as well as `config/` (your configuration and the encryption key `config/secret.key`), preferably **separately**.

## Database

By default, Estafette uses **H2**, an embedded database stored in a single file (`data/estafette.mv.db`). Nothing to install.

It also works with **MariaDB** or MySQL. The driver is included, and the full scenario was tested on MariaDB 11.4. In `config/application.yml`:

```yaml
spring:
  datasource:
    url: jdbc:mariadb://server:3306/estafette
    username: estafette
    password: ${ESTAFETTE_DB_PASSWORD:}
```

1. **The database must use `utf8mb4`.** Otherwise, emojis and Unicode bold (𝗯𝗼𝗹𝗱) cannot be stored. To check it, then fix it if needed, **before** the first startup:
   ```sql
   SELECT default_character_set_name FROM information_schema.schemata WHERE schema_name = 'estafette';
   ALTER DATABASE estafette CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
2. **User privileges:** Estafette creates and updates its tables at startup. It therefore needs `CREATE, ALTER, INDEX, REFERENCES, SELECT, INSERT, UPDATE, DELETE` on `estafette.*`.
3. **Dates are stored in UTC.** They are displayed in `app.timezone`.
4. **Images are stored in the database** (`LONGBLOB`), see "Image storage". `max_allowed_packet` must be at least 16 MB, which is MariaDB's default.
5. **Data is not copied over from H2** automatically. On first startup on MariaDB, Estafette recreates the `admin` / `changeme` account. To keep your data, see "Copying data between databases".
6. **Security:** do not expose port 3306 to the whole Internet. Ideally, Estafette runs on the same server and connects through `localhost`. Otherwise, restrict access with a firewall to Estafette's server address, and enable TLS (`?sslMode=verify-full`).

### PostgreSQL

Estafette also works with **PostgreSQL**. The driver is included, and the full scenario was tested on PostgreSQL 17 and 18. The `postgres` profile reads the database settings from environment variables:

```
SPRING_PROFILES_ACTIVE=postgres
ESTAFETTE_POSTGRES_HOST=…      ESTAFETTE_POSTGRES_PORT=5432
ESTAFETTE_POSTGRES_DATABASE=…  ESTAFETTE_POSTGRES_USERNAME=…  ESTAFETTE_POSTGRES_PASSWORD=…
```

Post text is stored as `text` and images as `bytea`, without "large objects".

Note: a `spring.datasource.*` set in `config/application.yml` takes precedence over the profile. Remove or comment it out if you use the profile.

In the cloud, the `DB_*` variables are simpler: see "Cloud deployment".

### Neon (Lakebase Postgres), optional

The **`neon` profile** reads the connection string that Neon provides:

```
SPRING_PROFILES_ACTIVE=neon  ./mvnw spring-boot:run        # PowerShell: $env:SPRING_PROFILES_ACTIVE="neon"
```

To make it the default database of an installation, put `spring.profiles.active: neon` in `config/application.yml`.

- The profile reads `DATABASE_URL` from the environment, or else from `.env.local` or `.env` (as written by `neon env pull`), and turns it into a JDBC configuration (SSL required, with certificate verification: `verify-full`). It **takes precedence over** `config/application.yml`.
- The application uses the **pooled connection** (`DATABASE_URL`), as Neon recommends. For a heavy operation such as a database copy, add `--estafette.neon.direct=true` to use the direct connection (`DATABASE_URL_UNPOOLED`).
- To test without touching production, create a Neon branch: it is an instant copy that can expire automatically.
- **Neon scale-to-zero:** the scheduler only queries the database when something is due (see "Scheduling"), and `/ping` does not touch it. Neon can therefore suspend when nobody is using Estafette. Still keep an eye on compute usage (CU-hours) on the free plan.

### Copying data between databases

To switch databases (H2 → MariaDB, MariaDB → PostgreSQL…) without losing anything, start Estafette **once** on the **new** database, with the address of the **old** one:

```
java -jar estafette.jar --server.port=0 --estafette.copy-from.url=jdbc:mariadb://old-server:3306/estafette --estafette.copy-from.username=estafette --estafette.copy-from.password=…
```

- The tool creates the tables in the new database, then copies users (with their passwords), posts, images, the Page directory and the Facebook connection. It keeps IDs and resets sequences, then **stops**. Afterwards, restart Estafette normally.
- Everything happens in **a single transaction**: if anything fails, the new database is left untouched. The scheduler is disabled during the copy, so that no post goes out.
- If the new database already contains data, the copy is refused. Add `--estafette.copy-from.overwrite=true` to replace it.
- **The encryption key must be the same** as the old installation's: `ESTAFETTE_SECRET_KEY` must hold the content of `config/secret.key`. Otherwise, the copied Facebook token is unreadable (the copy reports it) and the Page must be reconnected.
- Dates are converted correctly, whatever the time zone of either database.

## Image storage

By default (`estafette.images.storage=database`), images are **in the database**:
- **No files on the application's disk:** it can be deployed in a container or in the cloud, redeployed or moved without losing anything.
- **Only one thing to back up:** the database.
- **Images from an earlier version**, still in `app.upload-dir` (`data/uploads`), are **imported automatically** at startup. The log says so, and the folder can then be deleted.

To keep images on disk, set `estafette.images.storage: file`. They then go to `app.upload-dir`.

Images are served with a 30-day browser cache. This is safe: an image's name is unique and its content never changes.

## Cloud deployment (Koyeb, containers…)

`config/application.yml` stays on your machine: in the cloud, **everything goes through environment variables**.

Without `DB_HOST`, for example on a development machine, Estafette uses its local H2 database (`data/`).

The `Dockerfile` builds the jar itself (two stages: Maven, then a JRE image): `docker build -t estafette .` is enough. The "Docker" GitHub workflow publishes the image to Docker Hub on demand (Actions → Docker → Run workflow, tag `latest`) or when a `v1.2.3` tag is pushed; it needs the `DOCKERHUB_IMAGE` repository variable (for example `myaccount/estafette`) and the `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN` secrets. Run on `main`, it then redeploys the Koyeb service (uncheck "deploy" to skip it); this needs the `KOYEB_SERVICE` variable (`<app>/<service>`) and the `KOYEB_API_TOKEN` secret (Koyeb console → Settings → API).

| Variable | Value | Why |
|---|---|---|
| `DB_HOST`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` (secret) | provided by the host's PostgreSQL database | **enable PostgreSQL** (SSL required, server certificate verified). Optional: `DB_PORT`, `DB_SSLMODE` (`verify-full` by default; `require` for a database with a self-signed certificate: encrypted, but not verified) |
| `PORT` | provided by the host | listening port (8080 by default) |
| `ESTAFETTE_SECRET_KEY` | content of `config/secret.key` | **essential**: otherwise, a new key is generated on every redeployment and the Facebook token becomes unreadable |
| `ESTAFETTE_ADMIN_PASSWORD` | a real password | password of the `admin` account created on an empty database (otherwise `changeme`) |
| `ESTAFETTE_ORG_NAME`, `ESTAFETTE_ORG_URL`, `ESTAFETTE_ORG_LOGO_URL` | `My organization`, … | displayed name |
| `ESTAFETTE_APP_URL` | the public address (`https://…`) | links in emails |
| `FACEBOOK_APP_ID`, `FACEBOOK_APP_SECRET` (secret), `FACEBOOK_LOGIN_CONFIG_ID` (optional) | Meta app | "Se connecter avec Facebook" (Log in with Facebook) button |
| `FACEBOOK_PAGE_MENTIONING` | `false` (default) | `true` only if Meta granted *Page Mentioning* to the app |
| `FACEBOOK_PAGE_NAME` (optional), `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | … | emails |

- **A single instance.** The scheduler and the double-publication guard assume a single instance: do not scale it out.
- **No sleeping.** The instance must run continuously, otherwise scheduled posts do not go out while it sleeps. Koyeb's free instance goes to sleep after 1 hour without HTTP requests: the scheduler's work does not count. So set up a free external ping, for example on [cron-job.org](https://cron-job.org), that calls `https://<your-address>/ping` every 30 minutes. `/ping` answers `ok` without login, without a cookie and **without any database query**, so a "serverless" database can still scale to zero. If the instance sleeps anyway, a scheduled post goes out on wake-up if it is less than 2 h late; beyond that, it is marked as failed and administrators receive an email.
- **Behind the HTTPS proxy**, Estafette relies on the `X-Forwarded-*` headers (`server.forward-headers-strategy=native`): `Secure` session cookie, HSTS.

## Configure your organization

The code contains nothing specific to any organization. Each installation has its own **`config/application.yml`** file:
- it sits at the project root, and Spring Boot loads it automatically;
- it is ignored by git;
- it is read as UTF-8, so accents are fine.

To create it, copy `config/application.yml.exemple`:

```yaml
estafette:
  organization:
    name: My organization
    url: https://example.org
    logo-url: https://…/logo.png   # optional, square
facebook:
  page-id: ${FACEBOOK_PAGE_ID:}
  page-access-token: ${FACEBOOK_PAGE_TOKEN:}
```

The organization's name is shown in the header and on the login page. It is also the Page name used in the Facebook preview, unless `facebook.page-name` is set.

Everything can also be set through environment variables: `ESTAFETTE_ORG_NAME`, `ESTAFETTE_ORG_URL`, `ESTAFETTE_ORG_LOGO_URL`.

Do not put accented characters in `src/main/resources/application.properties`: Spring Boot reads `.properties` files as ISO-8859-1.

## Facebook does not render rich text

A Facebook post only contains **plain text**, with no HTML or Markdown. The editor therefore only offers what can be converted, server-side, at publication time (`FacebookTextConverter`):

| Editor            | On Facebook                                          |
|-------------------|------------------------------------------------------|
| **bold**, *italic* | Unicode characters 𝗯𝗼𝗹𝗱 / 𝘪𝘵𝘢𝘭𝘪𝘤                    |
| bulleted / numbered list | `• ` / `1. `                                  |
| link              | `text (https://…)` (Facebook makes the URL clickable) |
| paragraphs, emojis | kept as is                                          |

The preview next to the editor and on the review page is **exactly** the text that is sent. The administrator therefore approves what will actually be published.

> ⚠️ Unicode bold and italic are poorly read by screen readers, and Facebook search ignores them. Use them sparingly (title, keyword).

## Connecting the Facebook Page

### The "Se connecter avec Facebook" button (recommended)

This is the simplest way, but Estafette must be reachable over **HTTPS** at a public address.
1. In the Meta app, go to **Facebook Login for Business → Settings → Valid OAuth Redirect URIs** and add the callback address shown on Estafette's *Facebook* page, such as `https://your-address/admin/facebook/oauth/callback`.
2. Set `FACEBOOK_APP_ID` and `FACEBOOK_APP_SECRET`, both found in *App settings → Basic*. If your app uses Facebook Login for Business, also set `FACEBOOK_LOGIN_CONFIG_ID`: create a configuration in *Facebook Login for Business → Configurations*, with a user access token and the `pages_show_list`, `pages_read_engagement` and `pages_manage_posts` permissions. Without this variable, Estafette requests these permissions directly.
3. Restart, then click **Se connecter avec Facebook** in the *Facebook* menu. Facebook asks you to authorize the app and select the Page, then brings you back to Estafette to pick it.

The app secret stays in environment variables, never in the database. The callback from Facebook is protected by a random `state` parameter, unique to each attempt.

The manual method below remains available as a fallback.

### Manual method (Graph API Explorer)

Go to the **Facebook** menu (administrators). The wizard explains each step:

1. **Once:** create a Meta app at https://developers.facebook.com/apps/creation/ and choose the *Manage everything on your Page* use case. Failing that, choose *Other*, then the *Business* type.
2. In the [Graph API Explorer](https://developers.facebook.com/tools/explorer/), generate a token with the `pages_show_list`, `pages_read_engagement` and `pages_manage_posts` permissions. Make sure to **select the Page** when confirming.
3. Paste the app ID, its secret and this token into Estafette, then click **Rechercher mes pages** (Find my Pages).
4. Pick the Page. Estafette exchanges the token for a long-lived one, then retrieves a **non-expiring** Page token. It checks that this token works, then saves it.

Good to know:
- The **app secret** is only used for the exchange: it is never stored. No token is ever sent to the browser or written to the logs.
- The Page token is stored **encrypted** in the database (AES-256-GCM). The key comes from the `ESTAFETTE_SECRET_KEY` variable (at least 16 characters) or, failing that, from the `config/secret.key` file, generated on first startup. This file is kept apart from `data/`: a copy of the database alone does not allow publishing to the Page. **Back up this key** separately. If it is lost or changed, the *Facebook* page says so, publications fail with a clear message, and reconnecting the Page fixes it.
- A token stored in plain text by an earlier version is encrypted automatically at startup.
- The **Tester la connexion** (Test connection) button checks that the Page is still reachable.
- The token stops working if you change your Facebook password, lose your role on the Page, or delete the app. You then need to connect again.
- **Switch the Meta app to *Live* mode.** In *development* mode, the app can publish, but **only people with a role on the app can see the posts**: the public does not see them, or sees them without images. To go Live, Meta requires a privacy policy URL, a data deletion instructions URL, an icon and a category (*App settings → Basic*). Posts made in development mode then become visible to everyone. To publish to a Page you manage, with a token from an app administrator, standard access should be enough, without Meta review. Check in a private browsing window.

**Alternative: configuration.** The Page can also be set in `config/application.yml`, or through environment variables. A Page connected from the interface **takes precedence** over the configuration.

| Variable               | Purpose                                     |
|------------------------|---------------------------------------------|
| `FACEBOOK_PAGE_ID`     | numeric ID of the Page                      |
| `FACEBOOK_PAGE_TOKEN`  | **Page** access token                       |
| `FACEBOOK_PAGE_NAME`   | name shown in the preview                   |
| `FACEBOOK_GRAPH_VERSION` | Graph API version (default `v23.0`, check the [changelog](https://developers.facebook.com/docs/graph-api/changelog)) |
| `ESTAFETTE_ADMIN_USER` / `ESTAFETTE_ADMIN_PASSWORD` | first administrator |

Calls used (`GraphApiClient`):
- token exchange: `GET /oauth/access_token`, then the list of Pages: `GET /me/accounts`;
- text only: `POST /{page-id}/feed` with `message`;
- one image: `POST /{page-id}/photos` with `source` (file) and `caption`;
- several images: `POST /{page-id}/photos` with `published=false` for each, then `POST /{page-id}/feed` with `attached_media[i]={"media_fbid":"…"}`.

If Facebook returns an error (expired token, missing permission…), the post goes to **Publication failed**. The error message is shown and the administrator can **retry** without approving it again.

## Code layout

| Folder / class | Contents |
|---|---|
| `OrganizationProperties` | name, website, logo of the organization (estafette.organization.*) |
| `user/` | accounts, roles (COLLABORATOR, ADMIN), Spring Security (login form) |
| `post/` | Post entity, workflow (PostService), scheduler (PublishScheduler) |
| `image/` | image storage: in the database (DatabaseImageStorage, default) or on disk (FileImageStorage) |
| `text/` | HTML sanitizing (jsoup) and HTML → Facebook text conversion |
| `facebook/` | GraphApiClient (Graph API), FacebookSettings (current Page), RoutingFacebookPublisher (real or simulation) |
| `mention/` | Page directory for "@" mentions |
| `mail/` | AdminNotifier: email notifications for administrators |
| `migration/` | DatabaseCopy: copying data between databases |
| `web/` | Thymeleaf controllers, /ping |
| `templates/` | pages (Pico CSS + Quill editor, loaded from jsDelivr) |

Tests: `./mvnw test`. They cover text conversion, the full workflow, permissions, recovery after a Facebook error, and scheduling (on time, exactly once, too late, cancellation).

## Roadmap ideas

- Also notify the author by email when their post is published or sent back for changes.
- Translate the user interface.

## License

Estafette is distributed under the [Apache License 2.0](LICENSE).
