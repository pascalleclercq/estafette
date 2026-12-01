# Estafette

Spring Boot 4 / Java 21 / Thymeleaf / Quill. Build and test: `./mvnw test` (JDK 21 required).

## Languages
- Code, comments, logs, commit messages and docs: English.
- UI, e-mails and user-facing error messages: French (until i18n lands).
- README.md (English) and README.fr.md (French) must stay in sync: change both.

## Public repository
- Never commit secrets. `config/application.yml`, `config/secret.key`, `data/` and `deploy.sh`
  are git-ignored on purpose: never force-add them.
- Examples and test data use neutral names (exemple.org, "Mon association").

## Data and local runs
- `./data` may hold a real instance's data: never run tests or experiments against it.
  Use `--spring.datasource.url=jdbc:h2:mem:…` and a temporary `--app.upload-dir`.

## Portability (H2, MariaDB, PostgreSQL)
- No bare `@Lob`: use `@JdbcTypeCode(LONG32VARCHAR / LONG32VARBINARY)` with a length.
- A new table must also be handled by `migration/DatabaseCopy`.

## Scale-to-zero
- `/ping` must never touch the database.
- The scheduler only queries the database when something is due: keep it that way.

## Gotchas
- `application.properties` is read as ISO-8859-1: no accented characters in it.
  Instance configuration lives in YAML (UTF-8).
- Thymeleaf 3.1 forbids `T(...)` in expressions.
