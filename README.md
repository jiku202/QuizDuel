# QuizDuel

Daily random quiz battles for Grade 3 Araling Panlipunan (Philippine History).

```
QuizDuel/
├── src/                  React + Vite teacher web app
└── springboot-backend/   Spring Boot REST API (H2 database, JWT login)
```

## Run it (two terminals)

**1. Backend** — needs JDK 25+ and Maven (IntelliJ bundles Maven):
```bash
cd springboot-backend
mvn spring-boot:run          # http://localhost:5000
```
(or open `springboot-backend` in IntelliJ and run `QuizDuelApplication`)

**2. Frontend:**
```bash
npm install
npm run dev                  # http://localhost:5173
```

Log in as `teacher@school.edu.ph` / `password123` (demo data is created on the first backend start).
Keep the frontend on port 5173 — the API only accepts requests from that origin
(change `app.client-origin` in `springboot-backend/src/main/resources/application.properties` if needed).

See `springboot-backend/README.md` for the endpoint list, game rules and settings.

## Deploy

The frontend goes on **Vercel**; the Spring Boot backend needs an always-on host
(Railway, Fly.io, Render paid, …) because it is a JVM server with a once-a-minute scheduler.

**Backend** — deploy `springboot-backend/` with its `Dockerfile`, and set:

| Env var | Value |
|---|---|
| `JWT_SECRET` | long random string |
| `CLIENT_ORIGIN` | your Vercel URL, e.g. `https://quizduel.vercel.app` |
| `SEED_DEMO_DATA` | `false` (or `true` for the demo accounts) |
| `PORT` | usually set by the host automatically |

H2 stores data in `/app/data`: attach a persistent volume there, or point `DATABASE_URL`
(plus `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`) at a hosted database.

**Frontend** — import the repo in Vercel (framework: Vite) and set
`VITE_API_URL=https://<your-backend-host>/api`, then redeploy (it is baked in at build time).
`vercel.json` sends every route to `index.html` so React Router pages survive a refresh.
