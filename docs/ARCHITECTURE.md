# Architecture & Refactoring Plan

This document captures the current monorepo architecture and the recommended **architectural-level refactoring roadmap** across `backend/`, `frontend/`, and `agent/`.

## 1. High-Level Architecture

```text
                    ┌─────────────────────────────────────────┐
                    │           GitHub Pages (Static)         │
                    │  Angular prod build + data/pages/*.json │
                    │  (6 items/page, search-index.json)      │
                    └─────────────────────────────────────────┘

  ┌──────────────────────────────────────────────────────────────────────┐
  │                 Docker Compose / Future ECS Runtime                  │
  │                                                                      │
  │   frontend (Nginx :4200/80) ──/api/──▶ backend (Spring Boot :8080)   │
  │           │                                  ▲         │             │
  │           └──/agent/ (optional)──▶ agent     │         ▼             │
  │                                  (FastAPI :8000)   H2 / NASA API     │
  │                                  (Streamlit :8501)                   │
  │                                      │                               │
  │                                      ▼                               │
  │                             Ollama / Cloud LLM                       │
  └──────────────────────────────────────────────────────────────────────┘
```

Single source of truth for historical data: `backend/service/src/main/resources/apod_data.json` (updated daily by `.github/workflows/update-apod.yml`).

---

## 2. Backend (`backend/`) Refactoring Plan

### Completed in Monorepo Setup
- Added `spring-boot-starter-actuator` (`/actuator/health` with liveness/readiness probes).
- Added `springdoc-openapi-starter-webflux-ui` (`/swagger-ui.html`, `/v3/api-docs`).
- Allowlisted health and OpenAPI routes in `CookieAuthFilter`.
- Made session cookie `Secure` flag configurable (`app.cookie.secure`).
- Moved pagination from in-memory `findAll().skip().take()` to SQL `PageRequest`.
- Added DB-first lookup in `getApod(date)` with NASA API fallback.
- Added `application-dev.properties` and `application-prod.properties` (disabling H2 console and SQL logging in prod).
- Added CORS config via env var (`CORS_ALLOWED_ORIGINS`).
- Hardened `Dockerfile` (non-root user, `HEALTHCHECK`, `.dockerignore`).

### Architectural Refactoring Backlog
1. **Pick one web stack (WebFlux *or* MVC):** `service/build.gradle` includes both `spring-boot-starter-web` and `spring-boot-starter-webflux` alongside blocking JPA/H2.
   - *Recommended:* Either migrate to pure **Spring MVC** (simplest with JPA + virtual threads on Java 21) or wrap blocking JPA calls on `Schedulers.boundedElastic()` if staying on WebFlux.
2. **Externalize session & persistence for multi-task ECS:**
   - Replace in-memory `SessionService` map with Redis or stateless signed tokens (or drop auth entirely for public read-only GET endpoints and keep auth only for admin mutations).
   - Replace in-memory H2 + 13.5 MB bundled JSON with PostgreSQL (or SQLite/S3-backed snapshot) so container startup is instant and data isn't stored in git history.
3. **Structured API responses & errors:**
   - Introduce a standard `PageResponse<T>` envelope (items, offset, size, totalElements, hasNext) for `/api/v1/apods`.
   - Add request parameter validation (`@Min`, `@Max` on `_size` and `_offset`) and RFC 7807 `ProblemDetail` errors.
4. **Separate ingestion from serving:**
   - Keep `update-apod.js` as a scheduled batch job writing to the DB/object store instead of committing growing JSON files to `main`.

---

## 3. Frontend (`frontend/`) Refactoring Plan

### Completed in Monorepo Setup
- Fixed broken `document.cookie = "session-id=Authenticated"` bug in `ApodDataService`.
- Fixed 0-indexed offset and append-based infinite scroll (6 items per request instead of growing `_size` refetch).
- Added `ApodDataSource` abstraction (`ApiApodDataSource` vs `StaticPagesApodDataSource`) for dual hosting (Docker/API vs GitHub Pages).
- Made `APP_INITIALIZER` auth conditional (skipped in static GitHub Pages mode, non-blocking on error).
- Replaced dev-only `ng serve` Dockerfile with multi-stage `node:20-alpine` → `nginx:alpine` (with `/api/` proxy and `/healthz`).
- Added `scripts/build-static-pages.js` (Node.js) + `.github/workflows/deploy-pages.yml` for GitHub Pages with 6-item lazy-loaded JSON chunks.
- Removed dead files (`apod.effects.ts`, `wipe-dependencies.js`) and restricted `SafePipe` to `resourceUrl`.

### Architectural Refactoring Backlog
1. **Replace NgRx with Angular Signals:** The store currently tracks only 3 fields (`totalLikedImages`, `likedImages`, `fullRecordImageLoading`). A tiny signal-based `FavoritesStore` persisted to `localStorage` removes ~5 files and 4 `@ngrx/*` dependencies.
2. **Feature-based folder structure:** Move from flat `container/` to `features/gallery/`, `features/detail/`, `features/chat/`, and `core/data-sources/`.
3. **Route modernization:** Change `/fr?date=YYYY-MM-DD` to `/apod/:date` and lazy-load feature routes.
4. **AI Chat panel (API mode only):** Add an optional sliding chat drawer wired to `agent`'s FastAPI `/chat` endpoint (hidden in GitHub Pages builds via `environment.features.agentChat`).
5. **Upgrade Angular 17 → 18/19** and replace `semantic-ui-css` (unmaintained) with a lightweight CSS framework or Tailwind.

---

## 4. Agent (`agent/`) Refactoring Plan

### Completed in Monorepo Setup
- Split into clean modules: `src/config.py`, `src/client.py`, `src/schemas.py`, `src/agent.py`, `src/api.py` (FastAPI), `src/app.py` (Streamlit), `src/cli.py`.
- Fixed CLI `more` fallthrough bug and `dd-mm-yyyy` → `YYYY-MM-DD` date bug.
- Added Pydantic structured output parsing and ISO date validation.
- Added FastAPI service with `/health`, `/chat`, and `/chat/reset`.
- Replaced live-server test script with mocked `pytest` unit tests.
- Added non-root multi-stage `Dockerfile` + `.dockerignore`.

### Architectural Refactoring Backlog
1. **Pluggable LLM provider:** Abstract behind a factory (`LLM_PROVIDER=ollama|openai|gemini|bedrock`) so ECS deployments don't depend on local Ollama.
2. **Streaming responses (SSE):** Add `POST /chat/stream` emitting Server-Sent Events for real-time token streaming into Angular.
3. **True tool-calling agent:** Upgrade from single-shot JSON routing to LangChain/LangGraph tool-calling with explicit `get_apod_by_date` and `search_apods` tools.
4. **Stateless session storage:** Key conversation history by `session_id` (Redis or passed from client) instead of an in-memory dictionary before scaling past 1 FastAPI replica.
5. **Observability:** Add structured JSON logging, request correlation IDs, and LLM latency/error metrics.

---

## 5. Future ECS Readiness Checklist (No AWS Changes Made)

- All 3 Docker images are stateless, non-root, env-configured, and expose health checks.
- Next steps when ready for AWS:
  1. Push images to ECR via a GitHub Actions OIDC workflow.
  2. Create one ECS Fargate task definition (or 3 small services behind an ALB).
  3. Store secrets (`NASA_API_KEY`, LLM keys) in AWS Secrets Manager / SSM.
  4. Replace local H2 + Ollama with RDS Postgres (or S3 static shards) + Bedrock/Gemini API.
