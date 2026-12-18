# DV01 API gateway

Единая точка входа DV01 Calc: frontend обращается только к нему. Gateway проверяет сессию пользователя и передаёт
запросы сервисам auth, risk и parsing, как Spring Cloud Gateway: маршруты описаны в `application.yaml`, кода для
каждого эндпоинта нет. Ошибки самого gateway он отдаёт в том же JSON, что и сервисы.

## Место в архитектуре

- Frontend → gateway → auth service, risk service и parsing service. На сервере gateway слушает порт 8090, а nginx
  сервера передаёт ему `/api/`.
- Сессии gateway читает из Redis сервиса авторизации (`auth-redis` в `docker-compose.yaml` репозитория
  documentation): auth service создаёт их при входе. ID пользователя уходит в сервисы в заголовке `X-User-Id`.
- С Kafka и базами данных gateway не связан.

Схема всего проекта — в README репозитория
[documentation](https://gitlab.com/team-anonyms/dv01-calculation-module/documentation).

## Локальный запуск

Нужны JDK 25, Maven 3.9 и Docker.

1. Запустите Redis с сессиями из репозитория documentation (как заполнить его `.env` — в его README), а также
   сервисы, к которым нужны запросы: из образов или в dev-режиме по их README.
   ```bash
   docker compose up -d auth-redis
   ```
2. Создайте в корне этого репозитория файл `.env`: Quarkus читает его при запуске, а git его игнорирует.
   ```properties
   QUARKUS_HTTP_PORT=8090
   REDIS_URL=redis://localhost:6390
   REDIS_PASSWORD=admin
   ```
   Пароль должен совпадать с `.env` репозитория documentation (по умолчанию `admin`). Сервисы по умолчанию ищутся на
   localhost:8081, 8082 и 8083, то есть на их портах в dev-режиме. Для сервиса из образа укажите его порт, например
   `PARSING_SERVICE_URL=http://localhost:8093`. Порт 8090 — адрес gateway, который frontend использует по умолчанию,
   а CORS по умолчанию разрешает localhost с любым портом.
3. Запустите gateway в dev-режиме:
   ```bash
   mvn quarkus:dev
   ```
   Swagger UI с документацией всех сервисов — http://localhost:8090/q/swagger-ui.

Тесты — `mvn test`, Docker им не нужен.

## CI/CD

`.gitlab-ci.yml`:
- на merge request и на `main` запускаются тесты;
- на `main` собирается нативный образ (Mandrel) и публикуется в Docker Hub как
  `kekishev/stock-calculator-api-gateway:latest`;
- затем на сервере выполняются `docker compose pull api-gateway` и `docker compose up -d --no-deps api-gateway`.

Переменные GitLab для пайплайна описаны в README репозитория documentation.

## Routing

A request is handled by the first route of `gateway.routes` matching its path and method:

```yaml
- id: risk-service
  service: risk-service                     # a name from gateway.services
  paths: [/api/v1/scenario/**, /api/v1/calculator/**]
  methods: [GET, POST]                      # optional: every method by default
  rewrite-path: /api/v1/other               # optional: the request path is kept by default
  authenticated: true                       # default
```

- `/a/b/**` matches `/a/b` and every path under it; `/a/b` matches only itself.
- The request path, the query string, the body and headers are sent to the service as they are, so a new endpoint
  under a routed path needs no change of the gateway.
- `authenticated: true` requires the `session` cookie of the auth service. The gateway finds its user in Redis and sends
  the user ID in `X-User-Id`. The auth service (`gateway.session.service`) also gets the session ID in `X-Session-Id`,
  to end the session on logout; other services do not need this credential.
- `X-User-Id`, `X-Session-Id` and `Cookie` of clients are never sent to services: services trust these headers.

Every error is JSON `{"message": "...", "probableSolution": "..."}`. JSON errors of services are sent as they are;
an error of a service without a JSON body (an HTML page of Quarkus, an empty body) is replaced with this JSON and keeps
the status of the service. Errors of the gateway itself:

| Status | When |
|---|---|
| 401 | No session cookie, or the session has expired |
| 404 | No route for the path and the method, inside or outside `/api/v1` |
| 405 | A path outside `/api/v1` is routed only for other methods |
| 502 | The service is unavailable |
| 503 | Redis with sessions is unavailable |
| 504 | The service has sent nothing for `gateway.response-timeout` |

## Routes

| Gateway path | Service |
|---|---|
| `POST /api/v1/auth/registration`, `POST /api/v1/auth/login` (public) | auth: `POST /user`, `POST /auth` |
| `/api/v1/auth/me`, `/password` | auth: `/user`, `/user/password` |
| `/api/v1/user/**`, `/api/v1/admin/**`, `POST /api/v1/auth`, `POST /api/v1/auth/logout` | auth, as they are; `/admin` is only for administrators, the auth service checks the role |
| `/api/v1/scenario/**`, `/hypothetical-trade/**`, `/calculator/**`, `/risk-metric/**` | risk, as they are |
| `POST /api/v1/calculator/hypotheticalTrade` | risk: `POST /calculator/hypothetical-trade` |
| `/api/v1/snapshot/**`, `/api/v1/instrument/**` | parsing, as they are |
| `GET /api/v1/docs/{service}` (public) | OpenAPI document of the service, shown in `/q/swagger-ui` |
| `GET /api/v1/health` | the gateway itself |

## Configuration

| Variable | Default |
|---|---|
| `AUTH_SERVICE_URL` | `http://localhost:8081` |
| `RISK_SERVICE_URL` | `http://localhost:8082` |
| `PARSING_SERVICE_URL` | `http://localhost:8083` |
| `REDIS_URL`, `REDIS_PASSWORD` | `redis://redis:6379`, `secret`: the Redis of the auth service |
| `CORS_ORIGINS` | localhost with any port |

Only scheme, host and port of a service URL are used, so values ending with `/api/v1` work too.
