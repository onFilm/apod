# APOD Monorepo

Astronomy Picture of the Day (APOD) full-stack application consolidated into one repository:

- **`backend/`** — Spring Boot 3.3.1 (Java 17) API with H2 seeded from `apod_data.json`, NASA API fallback, Actuator health checks, and Swagger/OpenAPI docs.
- **`frontend/`** — Angular 17 gallery supporting both **GitHub Pages** (static 6-item lazy-loaded JSON chunks) and **Docker/API** mode.
- **`agent/`** — Python AI assistant (LangChain + Ollama) with **FastAPI** (`/health`, `/chat`), **Streamlit** UI, and CLI.
- **`scripts/build-static-pages.js`** — Node.js script that splits `apod_data.json` into 6-item JSON pages for GitHub Pages.
- **`docs/ARCHITECTURE.md`** — Architecture overview and ongoing refactoring plan for all three services.

## Run with Docker Compose

```bash
docker compose up --build
```

Services:
- **Frontend (Nginx):** http://localhost:4200 (health: `/healthz`)
- **Backend (Spring Boot):** http://localhost:8080 (health: `/actuator/health`, Swagger: `/swagger-ui.html`)
- **Agent API (FastAPI):** http://localhost:8000 (health: `/health`, docs: `/docs`)
- **Agent UI (Streamlit, optional profile):** `docker compose --profile ui up --build` → http://localhost:8501

To run Ollama inside Docker instead of using your host Ollama:

```bash
docker compose --profile with-ollama up --build
```

## GitHub Pages (Static Mode)

```bash
node scripts/build-static-pages.js
cd frontend && npm ci && npm run build:pages
```

This builds a backend-free static site that lazy-loads **6 APOD records at a time** from `data/pages/<n>.json`. Deployed automatically via `.github/workflows/deploy-pages.yml`.

## Guide for AI Agents

See [AGENTS.md](AGENTS.md).
