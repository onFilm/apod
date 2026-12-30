# AGENTS.md

Simple guide for AI coding agents working in the `apod` monorepo.

## Repo Layout

- `backend/` — Java 17 / Spring Boot 3.3.1 (WebFlux + JPA/H2) REST API, Swagger/OpenAPI, Actuator health checks, and `scripts/update-apod.js`.
- `frontend/` — Angular 17 standalone app. Supports two modes:
  - **GitHub Pages (static)**: lazy-loads 6 APOD objects per chunk from `data/pages/<n>.json`.
  - **Docker / API mode**: calls `/api/v1/*` on `backend/`.
- `agent/` — Python 3.11+ AI assistant (LangChain + Ollama) with FastAPI server (`src/api.py`), Streamlit UI (`src/app.py`), and CLI (`src/cli.py`).
- `scripts/` — Repo-level Node.js scripts (e.g. `build-static-pages.js` to shard `apod_data.json` into 6-item pages for GitHub Pages).
- `docs/` — Architecture & refactoring plan (`docs/ARCHITECTURE.md`).
- `.github/workflows/` — Path-filtered CI, daily APOD update, and GitHub Pages deployment.

## Rules

1. **Keep changes scoped** to the service folder(s) you're working on (`backend/`, `frontend/`, or `agent/`).
2. **Backend conventions**:
   - Checkstyle enforces Javadoc on classes and methods (`backend/checkstyle.xml`).
   - JaCoCo enforces 90% instruction and branch coverage per class in `backend/service/build.gradle`.
   - Public endpoints (`/actuator/health/**`, `/swagger-ui/**`, `/v3/api-docs/**`, `/api/v1/authenticate`) must stay allowlisted in `CookieAuthFilter`.
3. **Frontend conventions**:
   - Never hardcode backend hosts — use `environment.apiUrl` and `ApodDataSource`.
   - Never break static mode (GitHub Pages must work with zero backend calls).
   - Default page size is `6` (0-indexed pages / offsets).
4. **Agent conventions**:
   - Dates sent to `/api/v1/apod` must be ISO `YYYY-MM-DD`.
   - Read all config (`API_BASE`, `LLM_PROVIDER`, `GEMINI_*`, `OPENAI_*`, `OLLAMA_*`, `AGENT_TIMEOUT_SECONDS`) from `src/config.py`, and create models through `src/llm.py`.
   - Unit tests must mock HTTP and LLM calls (never require a live backend or Ollama).
5. **Data**:
   - Single canonical dataset: `backend/service/src/main/resources/apod_data.json`.
   - Do not commit generated static shards (`frontend/public/data/` or `frontend/src/assets/data/`). Generate them in CI/build with `node scripts/build-static-pages.js`.
6. **Deployments**:
   - No EC2 or Oracle SSH deploy scripts. Keep Dockerfiles multi-stage, non-root, env-configured, and health-checked (ECS-ready).

## Quick Commands

```bash
# Run full stack locally
docker compose up --build

# Backend
cd backend && ./gradlew clean test checkstyleMain checkstyleTest

# Frontend
cd frontend && npm ci && npm run build

# Static 6-item JSON chunks for GitHub Pages
node scripts/build-static-pages.js

# Agent
cd agent && pip install -r requirements.txt && pytest
```
