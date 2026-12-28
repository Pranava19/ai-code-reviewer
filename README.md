# ai-code-reviewer

A Spring Boot 3 application built with Maven and Java 21 that receives GitHub pull request webhooks, fetches PR diffs, runs structured code reviews with Gemini, posts inline review comments back to GitHub, and stores review history in PostgreSQL with idempotent deduplication.

## Prerequisites

- Java 21+
- PostgreSQL (or Docker)

## Running Locally

```powershell
$env:GITHUB_WEBHOOK_SECRET="<your-webhook-secret>"
$env:GITHUB_TOKEN="<your-github-token>"
$env:GEMINI_API_KEY="<your-gemini-api-key>"
$env:DB_URL="jdbc:postgresql://localhost:5432/ai_code_reviewer"
$env:DB_USER="postgres"
$env:DB_PASSWORD="<your-db-password>"
.\mvnw.cmd spring-boot:run
```

The application starts on port `8080` (configurable via `PORT`).

## Endpoints

- `GET /health` — returns `ok`
- `GET /actuator/health` — Spring Boot Actuator health endpoint
- `POST /webhook/github` — GitHub webhook receiver (`X-Hub-Signature-256` verified)
- `GET /api/reviews?repo={owner/repo}` — query persisted review history (optional `&pr={number}`)

## Running with Docker

Set your secrets in your shell, then start PostgreSQL and the app together:

```powershell
$env:GITHUB_WEBHOOK_SECRET="<your-webhook-secret>"
$env:GITHUB_TOKEN="<your-github-token>"
$env:GEMINI_API_KEY="<your-gemini-api-key>"
docker compose up --build
```

The app runs on `http://localhost:8080`, and Flyway automatically applies database migrations on startup.

## Deploying to Render

1. Push this repository to GitHub and create a PostgreSQL database (Render Postgres or Neon).
2. On Render, create a **New → Blueprint** pointing to this repo (`render.yaml` configures a Docker web service with `healthCheckPath: /health`).
3. Fill in the required environment variables (marked `sync: false`):
   - `DB_URL` — JDBC URL (e.g., `jdbc:postgresql://<host>:5432/<db>?sslmode=require`)
   - `DB_USER` — database username
   - `DB_PASSWORD` — database password
   - `GITHUB_WEBHOOK_SECRET` — webhook HMAC secret
   - `GITHUB_TOKEN` — fine-grained GitHub PAT (`Pull requests: Read and write`, `Contents: Read`, `Metadata: Read`)
   - `GEMINI_API_KEY` — Google AI Studio API key
4. Deploy and wait for `GET /health` to return `200 ok`.
5. In GitHub → **Settings → Webhooks**, replace the temporary `ngrok` Payload URL with:
   `https://<your-render-service>.onrender.com/webhook/github`
