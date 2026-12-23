# AERO Backend (`aero-backend`)

Java 21 + Spring Boot `3.4.1` Modular Monolith for the **AERO Travel Planner** (`https://aero-backend-muy9.onrender.com`).

## Modules
- `com.aero.identity` — Google JWKS ID-token login (`POST /api/auth/google`, `/api/auth/oauth/{provider}`), dev login (`ALLOW_DEV_LOGIN`), and 7-day JWT issuance (`SecurityConfig`).
- `com.aero.trips` — Trips, Days, Stops, idempotent offline outbox sync (`POST /api/trips/{id}/sync`), server-driven BYO-AI prompt categories stored in PostgreSQL and read through Redis (`GET /api/trips/import/categories` with `Cache-Control: max-age=300, public`, `ETag`, `304`, plus `X-Admin-Key`-guarded write-through `PUT /api/trips/import/categories/{categoryKey}`, `PUT /api/trips/import/categories/{categoryKey}/options/{optionKey}`, and `POST /api/trips/import/categories/refresh`), and `$0` BYO-AI prompt/JSON import (`/api/trips/import/prompt`, `/ai-text`, `/ai-json`).
- `com.aero.sharing` — Role-based access control (`OWNER`, `EDITOR`, `COMMENTER`, `VIEWER`) & HMAC-SHA256 share links (`/api/shared/{token}` with viewer confirmation-code masking).
- `com.aero.messaging` — Transactional Outbox (`outbox_events`) + swappable `EventBus` (`rabbitmq` today -> `kafka` later via `MESSAGING_BROKER=kafka`).
- `com.aero.presence` — Upstash Redis `ZSET` online viewers (`45s` TTL) + SSE stream (`/api/trips/{id}/presence/stream`) + `InMemoryPresenceStore` fallback (`PRESENCE_STORE=memory`).
- `com.aero.media` — Cloudflare R2 pre-signed upload/download URLs (`POST /photos/presign`, `POST /photos/{photoId}/confirm`, `GET /photos`).

## Database & Migrations (`Flyway`)
- `src/main/resources/db/migration/V1__init_schema.sql` — Core tables (`users`, `trips`, `trip_members`, `trip_days`, `stops`, `photos`, `sync_idempotency`, `outbox_events`).
- `src/main/resources/db/migration/V2__prompt_categories.sql` — Server-driven BYO-AI tables (`prompt_categories`, `prompt_category_options`) seeded with default `interests` and `budget` categories/options.

*(Never edit already-applied migrations; add `V3__...`, `V4__...` for subsequent schema changes.)*

## Quick Start (Managed Free Tiers OR Local Docker)

1. Copy `.env.example` to `.env` (`.env` is gitignored and auto-imported by `spring.config.import` in `application.yml`):
   ```powershell
   copy .env.example .env
   ```
2. Fill in your managed free-tier keys in `.env` (**Supabase** PostgreSQL Session Pooler, **CloudAMQP** RabbitMQ, **Upstash** Redis, **Cloudflare R2**, **Google OAuth**, and optional `CATALOG_ADMIN_KEY` for category write endpoints), **or** keep localhost values and start local services with Docker Desktop:
   ```powershell
   docker compose up -d
   ```
3. Run unit & `@WebMvcTest` suites (PowerShell with JDK 25):
   ```powershell
   $env:JAVA_HOME = "C:\Users\saika\.jdks\openjdk-25.0.1"
   $mvn = "C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.4\plugins\maven\lib\maven3\bin\mvn.cmd"
   & $mvn -f "d:\travel-planner\backend\pom.xml" test
   ```
4. Build and run with Docker (or `& $mvn spring-boot:run`):
   ```powershell
   docker build -t aero-backend .
   docker run --env-file .env -p 8080:8080 aero-backend
   ```
5. Inspect Swagger / OpenAPI docs:
   - Local: `http://localhost:8080/swagger-ui/index.html` and `http://localhost:8080/v3/api-docs.yaml`
   - Live Render: `https://aero-backend-muy9.onrender.com/swagger-ui/index.html`
