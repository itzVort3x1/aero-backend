# AERO Backend (`aero-backend`)

Java 21 + Spring Boot Modular Monolith for the AERO Travel Planner.

## Modules
- `com.aero.identity` — Google ID token login + JWT session issuance
- `com.aero.trips` — Trips, Days, Stops & idempotent offline outbox sync (`POST /api/trips/{id}/sync`)
- `com.aero.sharing` — Role-based access control (`OWNER`, `EDITOR`, `COMMENTER`, `VIEWER`) & HMAC-SHA256 share links
- `com.aero.messaging` — Transactional Outbox + swappable `EventBus` (`rabbitmq` today -> `kafka` later via `MESSAGING_BROKER=kafka`)
- `com.aero.presence` — Upstash Redis `ZSET` online viewers + SSE stream (`/api/trips/{id}/presence/stream`)
- `com.aero.media` — Cloudflare R2 pre-signed upload/download URLs + GPS masking for read-only viewers

## Quick Start (Cloud Free Tiers OR Local Docker)

1. Copy `.env.example` to `.env`:
   ```powershell
   copy .env.example .env
   ```
2. Fill in your managed free-tier keys in `.env` (**Neon** Postgres, **CloudAMQP** RabbitMQ, **Upstash** Redis, **Cloudflare R2**, **Google OAuth**), **or** keep the localhost values and start local services with Docker Desktop:
   ```powershell
   docker compose up -d
   ```
3. Run the backend (using Docker if Java/Maven aren't installed locally):
   ```powershell
   docker build -t aero-backend .
   docker run --env-file .env -p 8080:8080 aero-backend
   ```
   *(If Java 21 + Maven are installed locally, you can run `mvn spring-boot:run` after loading `.env`.)*

4. Inspect Swagger / OpenAPI docs (for generating `aero-android` & `aero-ios` models):
   - `http://localhost:8080/swagger-ui/index.html`
   - `http://localhost:8080/v3/api-docs.yaml`
